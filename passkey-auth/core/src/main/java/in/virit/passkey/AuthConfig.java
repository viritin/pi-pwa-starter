package in.virit.passkey;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What the settings mean right now. With {@code passkey.enabled=false} nothing is
 * enforced and the application behaves exactly as it would without this library.
 * <p>
 * A public demo adds open registration on top: anyone may create an account with
 * a free username, always as an ordinary user, never as an administrator. The
 * number of accounts is capped and, with a retention set, old ones are removed.
 */
public class AuthConfig {

    private final PasskeySettings settings;
    private final UserStore users;
    private final SetupCode setupCode;

    public AuthConfig(PasskeySettings settings, UserStore users) {
        this.settings = settings;
        this.users = users;
        this.setupCode = new SetupCode(settings);
    }

    public boolean authEnabled() {
        return settings.enabled();
    }

    /** True when anyone may create an account for themselves on the sign-in page. */
    public boolean openRegistration() {
        return settings.enabled() && settings.openRegistration();
    }

    public ViewAccess.DefaultAccess defaultAccess() {
        return settings.defaultAccess();
    }

    /** The roles an administrator can hand out: administrator first, then the application's own. */
    public List<String> assignableRoles() {
        return Stream.concat(Stream.of(User.ADMIN), settings.roles().stream().map(String::trim))
                .filter(role -> !role.isEmpty() && !role.equals(User.USER))
                .distinct().toList();
    }

    /** What to call the application: its name, or else the host it is at. */
    public String appName() {
        return settings.appName().orElseGet(() -> URI.create(settings.origin()).getHost());
    }

    /** The configured language of this library's texts, or null. */
    String language() {
        return settings.language().orElse(null);
    }

    public int maxUsers() {
        return settings.maxUsers();
    }

    public Optional<Duration> accountRetention() {
        return settings.accountRetention();
    }

    SetupCode setupCode() {
        return setupCode;
    }

    /**
     * Tells in the log how to register the first administrator, if there is none;
     * called by the platform once the application is up.
     */
    public void announceSetup() {
        if (bootstrapMode()) {
            setupCode.announce();
        }
    }

    /**
     * True while sign-in is required but no passkey has been registered yet: the
     * one window in which the first administrator may enroll without an invite,
     * by giving the {@link SetupCode}.
     * Never with open registration, where the first visitor would otherwise
     * become the administrator.
     */
    public boolean bootstrapMode() {
        return settings.enabled() && !settings.openRegistration() && !users.hasAnyCredential();
    }
}
