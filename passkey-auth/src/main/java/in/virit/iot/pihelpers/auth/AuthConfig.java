package in.virit.iot.pihelpers.auth;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The single switch for the optional passkey login. With
 * {@code starter.auth.enabled=false} (the default) nothing is enforced and the
 * application behaves exactly as it did before authentication existed.
 * <p>
 * A public demo adds open registration on top: anyone may create an account with
 * a free username, always as an ordinary user, never as an administrator. The
 * number of accounts is capped and, with a retention set, old ones are removed.
 */
@ApplicationScoped
public class AuthConfig {

    @ConfigProperty(name = "starter.auth.enabled", defaultValue = "false")
    boolean enabled;

    @ConfigProperty(name = "starter.auth.open-registration", defaultValue = "false")
    boolean openRegistration;

    @ConfigProperty(name = "starter.auth.max-users", defaultValue = "500")
    int maxUsers;

    /** How long an account lives, counted from its first passkey; empty keeps accounts. */
    @ConfigProperty(name = "starter.auth.account-retention")
    Optional<Duration> accountRetention;

    /** Who may open a view without an access annotation, see {@link ViewAccess}. */
    @ConfigProperty(name = "starter.auth.default-access", defaultValue = "signed-in")
    ViewAccess.DefaultAccess defaultAccess;

    /** The application's own roles, offered in the Users view next to administrator. */
    @ConfigProperty(name = "starter.auth.roles")
    Optional<List<String>> roles;

    /** The application's name, used in invite share texts. */
    @ConfigProperty(name = "starter.app.name", defaultValue = "Pi App")
    String appName;

    @Inject
    UserStore users;

    public boolean authEnabled() {
        return enabled;
    }

    /** True when anyone may create an account for themselves on the sign-in page. */
    public boolean openRegistration() {
        return enabled && openRegistration;
    }

    public ViewAccess.DefaultAccess defaultAccess() {
        return defaultAccess;
    }

    /** The roles an administrator can hand out: administrator first, then the application's own. */
    public List<String> assignableRoles() {
        return Stream.concat(Stream.of(User.ADMIN), roles.orElseGet(List::of).stream().map(String::trim))
                .filter(role -> !role.isEmpty() && !role.equals(User.USER))
                .distinct().toList();
    }

    public String appName() {
        return appName;
    }

    public int maxUsers() {
        return maxUsers;
    }

    public Optional<Duration> accountRetention() {
        return accountRetention;
    }

    /**
     * True while sign-in is required but no passkey has been registered yet: the
     * one window in which the first administrator may enroll without an invite.
     * Never with open registration, where the first visitor would otherwise
     * become the administrator.
     */
    public boolean bootstrapMode() {
        return enabled && !openRegistration && !users.hasAnyCredential();
    }
}
