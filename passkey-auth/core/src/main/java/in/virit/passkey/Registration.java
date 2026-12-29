package in.virit.passkey;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Who may register a passkey, and for which account: someone with a valid
 * invitation, once the first administrator in {@link AuthConfig#bootstrapMode()}
 * with the {@link SetupCode},
 * or anyone claiming a free username under {@link AuthConfig#openRegistration()}.
 * <p>
 * The platform's registration endpoints ask {@link #begin} before they give the
 * browser a challenge, let the framework verify the answer, and hand the passkey to
 * {@link #complete}. The username always comes from the server-side invitation when
 * there is one, never from the request.
 */
public class Registration {

    /** Answers a GET with the creation options; an invitation's token follows as a path segment. */
    public static final String OPTIONS_PATH = "/passkey/register-options";
    /** Takes a POST of the created credential; an invitation's token follows as a path segment. */
    public static final String REGISTER_PATH = "/passkey/register";

    /** The request header that carries the {@link SetupCode} to both. */
    public static final String SETUP_CODE_HEADER = "Passkey-Setup-Code";

    /** What a username may be: usable as a file name, and not too long. */
    public static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9._-]{1,32}");
    /** Spring Security calls every visitor who has not signed in by this name. */
    private static final String RESERVED = "anonymousUser";

    private final AuthConfig auth;
    private final UserStore users;

    /**
     * The display name given with a challenge request, by username: the request that
     * follows it carries the username alone. Kept briefly and bounded, as anyone can
     * ask for challenges.
     */
    private final Map<String, PendingName> pendingDisplayNames = new ConcurrentHashMap<>();

    private record PendingName(String displayName, Instant at) {
    }

    public Registration(AuthConfig auth, UserStore users) {
        this.auth = auth;
        this.users = users;
    }

    /** What the browser asks for; anything but the token may be missing or made up. */
    public record Request(String token, String username, String displayName, String setupCode) {
    }

    /** The account a passkey may be registered for. */
    public record Account(String username, String displayName) {
    }

    /** Registration is not possible; the message can be shown to the visitor. */
    public static class RefusedException extends RuntimeException {
        RefusedException(String message) {
            super(message);
        }
    }

    /**
     * The account to create a challenge for.
     *
     * @throws RefusedException if this visitor may not register
     */
    public Account begin(Request request) {
        Target target = target(request);
        rememberDisplayName(target.username(), request.displayName());
        return new Account(target.username(), target.displayName());
    }

    /**
     * Adds a passkey, already verified by the framework, to its account, creating the
     * account when it is new and spending the invitation. Asks again who may register:
     * of two people using the same chance at once, only the first gets through.
     *
     * @throws RefusedException if this visitor may no longer register
     */
    public synchronized User complete(Request request, Credential credential) {
        Target target = target(request);
        if (!target.newAccount()) {
            users.ensureUser(target.username(), target.displayName(), target.roles());
        } else if (!users.createIfAbsent(target.username(), target.displayName(), target.roles())) {
            throw new RefusedException("That username was just taken. Pick another.");
        }
        users.addCredential(target.username(), credential);
        if (request.token() != null) {
            users.consumeInvite(request.token());
        }
        pendingDisplayNames.remove(target.username());
        return users.find(target.username()).orElseThrow();
    }

    private Target target(Request request) {
        if (!auth.authEnabled()) {
            throw new RefusedException("Sign-in is not in use.");
        }
        if (request.token() != null) {
            InviteToken invite = users.findInvite(request.token()).filter(InviteToken::valid)
                    .orElseThrow(() -> new RefusedException("This registration link is invalid or has expired."));
            // The account as it is now: its roles may have changed since the link was made
            return users.find(invite.username())
                    .map(user -> new Target(user.username(), user.displayName(), user.roles(), false))
                    .orElseThrow(() -> new RefusedException("The account for this registration link no longer exists."));
        }
        String username = request.username() == null ? "" : request.username().trim();
        if (auth.bootstrapMode()) {
            requireNoProblem(setupCodeProblem(request.setupCode()));
            requireNoProblem(nameProblem(username));
            return new Target(username, displayName(request, username), Set.of(User.ADMIN, User.USER), false);
        }
        if (auth.openRegistration()) {
            requireNoProblem(openRegistrationProblem(username));
            return new Target(username, displayName(request, username), Set.of(User.USER), true);
        }
        throw new RefusedException("Registration is only possible through an invitation link.");
    }

    private static void requireNoProblem(String problem) {
        if (problem != null) {
            throw new RefusedException(problem);
        }
    }

    /** Why this setup code does not do, or null if it does; the setup form asks first, here it is enforced. */
    String setupCodeProblem(String code) {
        return auth.setupCode().matches(code) ? null : "Not the setup code. It is in the log of the server.";
    }

    private static String nameProblem(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            return "Use 1–32 letters, numbers, dots, dashes or underscores.";
        }
        return username.equalsIgnoreCase(RESERVED) ? "That username is reserved. Pick another." : null;
    }

    /**
     * Why this username cannot be claimed under open registration right now, or
     * null if it can. The sign-up form asks the same before starting the ceremony,
     * so the user sees the reason; here it is enforced.
     */
    public String openRegistrationProblem(String username) {
        String problem = nameProblem(username);
        if (problem != null) {
            return problem;
        }
        if (users.taken(username)) {
            return "That username is taken. Pick another.";
        }
        if (users.count() >= auth.maxUsers()) {
            return "This demo has as many accounts as it can take right now. Try again later.";
        }
        return null;
    }

    /** The display name from this request, or the one given with the challenge, or the username; kept short. */
    private String displayName(Request request, String username) {
        String given = request.displayName();
        if (given == null) {
            PendingName pending = pendingDisplayNames.get(username);
            given = pending == null ? null : pending.displayName();
        }
        if (given == null || given.isBlank()) {
            return username;
        }
        given = given.trim();
        return given.length() > 64 ? given.substring(0, 64) : given;
    }

    private void rememberDisplayName(String username, String displayName) {
        Instant now = Instant.now();
        pendingDisplayNames.values().removeIf(p -> p.at().isBefore(now.minus(Duration.ofMinutes(10))));
        if (displayName != null && !displayName.isBlank() && pendingDisplayNames.size() < 1000) {
            pendingDisplayNames.put(username, new PendingName(displayName, now));
        }
    }

    /** {@code newAccount}: the username is claimed by this registration rather than given beforehand. */
    private record Target(String username, String displayName, Set<String> roles, boolean newAccount) {
    }
}
