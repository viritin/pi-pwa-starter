package in.virit.passkey;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * An application user, stored as one JSON file. Passwordless: identity is proven
 * by the registered {@link Credential}s (passkeys). The platform's own security
 * gets the {@code roles} too.
 */
public record User(String username, String displayName, Set<String> roles, List<Credential> credentials) {

    /** May manage users. */
    public static final String ADMIN = "admin";
    /** Everyone with an account. */
    public static final String USER = "user";

    public User {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        credentials = credentials == null ? List.of() : List.copyOf(credentials);
    }

    public static User of(String username, String displayName, Set<String> roles) {
        return new User(username, displayName, new LinkedHashSet<>(roles), List.of());
    }

    public boolean isAdmin() {
        return roles.contains(ADMIN);
    }

    public User withAdded(Credential credential) {
        var next = new ArrayList<>(credentials);
        next.add(credential);
        return new User(username, displayName, roles, next);
    }

    public User withProfile(String displayName, Set<String> roles) {
        return new User(username, displayName, roles, credentials);
    }
}
