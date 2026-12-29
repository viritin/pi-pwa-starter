package in.virit.passkey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Users and their passkeys as one JSON file per record under
 * {@code passkey.users-dir}: no database, just a handful of files a person can
 * read, back up or delete. Everything is cached in memory so reads (which happen
 * on every authenticated request, on Quarkus also on the event loop) never touch
 * the disk; only writes do. For one server process: two would not see each
 * other's changes.
 */
public class UserStore {

    private static final Logger LOG = LoggerFactory.getLogger(UserStore.class);

    /** Jackson 3, which Vaadin already brings; instants as ISO-8601 strings in the files. */
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private final Path root;
    private final Consumer<UserDeleted> onDeleted;

    private final ConcurrentHashMap<String, User> usersByName = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> userByCredentialId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, InviteToken> invitesByToken = new ConcurrentHashMap<>();

    /**
     * Reads what is stored in the directory, which need not exist yet.
     *
     * @param onDeleted told of each removed user; the platform publishes it as an event
     */
    public UserStore(Path root, Consumer<UserDeleted> onDeleted) {
        this.root = root;
        this.onDeleted = onDeleted;
        readAll(usersDir(), User.class).forEach(this::index);
        readAll(invitesDir(), InviteToken.class).forEach(i -> invitesByToken.put(i.token(), i));
        LOG.info("Loaded {} user(s) and {} invite(s) from {}",
                usersByName.size(), invitesByToken.size(), root.toAbsolutePath());
    }

    // --- users -----------------------------------------------------------

    public Optional<User> find(String username) {
        return Optional.ofNullable(usersByName.get(username));
    }

    /**
     * True when the name, in upper or lower case, belongs to someone. Names that
     * differ only by case would share a file on a Mac or Windows, and confuse people
     * anywhere.
     */
    public boolean taken(String username) {
        return usersByName.keySet().stream().anyMatch(username::equalsIgnoreCase);
    }

    public List<User> all() {
        return List.copyOf(usersByName.values());
    }

    public Optional<Located> findByCredentialId(String credentialId) {
        String username = userByCredentialId.get(credentialId);
        if (username == null) {
            return Optional.empty();
        }
        return find(username).flatMap(u -> u.credentials().stream()
                .filter(c -> c.credentialId().equals(credentialId)).findFirst()
                .map(c -> new Located(username, c)));
    }

    public Set<String> rolesFor(String username) {
        return find(username).map(User::roles).orElseGet(Set::of);
    }

    /** True once any passkey exists; drives {@link AuthConfig#bootstrapMode()}. */
    public boolean hasAnyCredential() {
        return !userByCredentialId.isEmpty();
    }

    /** Creates the user if new, or updates the profile of an existing one, keeping any credentials. */
    public synchronized void ensureUser(String username, String displayName, Set<String> roles) {
        User user = usersByName.get(username);
        user = user == null ? User.of(username, displayName, roles) : user.withProfile(displayName, roles);
        save(user);
    }

    /**
     * Changes an existing user's display name and roles, keeping the passkeys.
     *
     * @throws IllegalStateException if the user is gone, or it would leave no administrator
     */
    public synchronized void updateProfile(String username, String displayName, Set<String> roles) {
        User user = find(username)
                .orElseThrow(() -> new IllegalStateException("The user " + username + " no longer exists."));
        if (!roles.contains(User.ADMIN) && isOnlyAdmin(user)) {
            throw new IllegalStateException(username + " is the only administrator.");
        }
        save(user.withProfile(displayName, roles));
    }

    /**
     * True when nobody else could manage users: this is the one administrator with
     * a passkey. Others who have not registered theirs yet cannot sign in.
     */
    public boolean isOnlyAdmin(User user) {
        return canAdminister(user) && usersByName.values().stream()
                .noneMatch(other -> !other.username().equals(user.username()) && canAdminister(other));
    }

    private static boolean canAdminister(User user) {
        return user.isAdmin() && !user.credentials().isEmpty();
    }

    /**
     * Claims a username for a new account: creates the user unless the name is
     * taken, as one step, so two people registering the same name at once cannot
     * both end up with a passkey on one account.
     *
     * @return false if a user of that name already exists
     */
    public synchronized boolean createIfAbsent(String username, String displayName, Set<String> roles) {
        if (taken(username)) {
            return false;
        }
        save(User.of(username, displayName, roles));
        return true;
    }

    public int count() {
        return usersByName.size();
    }

    public synchronized void addCredential(String username, Credential credential) {
        User user = usersByName.getOrDefault(username, User.of(username, username, Set.of(User.USER)));
        save(user.withAdded(credential));
    }

    public synchronized void updateCounter(String credentialId, long counter) {
        findByCredentialId(credentialId).ifPresent(located -> {
            User user = usersByName.get(located.username());
            List<Credential> updated = user.credentials().stream()
                    .map(c -> c.credentialId().equals(credentialId) ? c.withCounter(counter) : c)
                    .toList();
            save(new User(user.username(), user.displayName(), user.roles(), updated));
        });
    }

    /**
     * Removes the user, their passkeys and any registration links to the account.
     *
     * @throws IllegalStateException if this is the only administrator
     */
    public synchronized void delete(String username) {
        if (find(username).filter(this::isOnlyAdmin).isPresent()) {
            throw new IllegalStateException(username + " is the only administrator.");
        }
        invitesByToken.values().removeIf(invite -> {
            boolean theirs = invite.username().equals(username);
            if (theirs) {
                deleteFile(inviteFile(invite.token()));
            }
            return theirs;
        });
        User removed = usersByName.remove(username);
        if (removed != null) {
            removed.credentials().forEach(c -> userByCredentialId.remove(c.credentialId()));
            deleteFile(userFile(username));
            onDeleted.accept(new UserDeleted(username));
        }
    }

    /** Fired after a user is removed, so data kept elsewhere for that user can go too. */
    public record UserDeleted(String username) {
    }

    private void save(User user) {
        User previous = usersByName.put(user.username(), user);
        if (previous != null) {
            previous.credentials().forEach(c -> userByCredentialId.remove(c.credentialId()));
        }
        user.credentials().forEach(c -> userByCredentialId.put(c.credentialId(), user.username()));
        write(userFile(user.username()), user);
    }

    private void index(User user) {
        usersByName.put(user.username(), user);
        user.credentials().forEach(c -> userByCredentialId.put(c.credentialId(), user.username()));
    }

    // --- invites ---------------------------------------------------------

    public InviteToken createInvite(String username, String displayName, Set<String> roles, Duration validFor) {
        var invite = new InviteToken(newToken(), username, displayName, roles, Instant.now().plus(validFor), false);
        invitesByToken.put(invite.token(), invite);
        write(inviteFile(invite.token()), invite);
        return invite;
    }

    public Optional<InviteToken> findInvite(String token) {
        return Optional.ofNullable(invitesByToken.get(token));
    }

    public synchronized void consumeInvite(String token) {
        InviteToken invite = invitesByToken.get(token);
        if (invite != null) {
            invite = invite.consumed();
            invitesByToken.put(token, invite);
            write(inviteFile(token), invite);
        }
    }

    // --- paths & IO ------------------------------------------------------

    public Path root() {
        return root;
    }

    private Path usersDir() {
        return root().resolve("users");
    }

    private Path invitesDir() {
        return root().resolve("invites");
    }

    private Path userFile(String username) {
        return usersDir().resolve(safe(username) + ".json");
    }

    private Path inviteFile(String token) {
        return invitesDir().resolve(token + ".json");
    }

    private <T> List<T> readAll(Path dir, Class<T> type) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .flatMap(p -> {
                        try {
                            return Stream.of(MAPPER.readValue(Files.readString(p), type));
                        } catch (IOException | RuntimeException e) {
                            LOG.warn("Skipping unreadable {}", p, e);
                            return Stream.empty();
                        }
                    }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void write(Path file, Object value) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value));
        } catch (IOException e) {
            throw new IllegalStateException("Could not write " + file + ": " + e.getMessage(), e);
        }
    }

    private void deleteFile(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.warn("Could not delete {}", file, e);
        }
    }

    /** Keep a username usable as a file name; the UI restricts input to this shape too. */
    static String safe(String username) {
        return username.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String newToken() {
        var bytes = new byte[24];
        new java.security.SecureRandom().nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** A credential together with the username that owns it. */
    public record Located(String username, Credential credential) {
    }
}
