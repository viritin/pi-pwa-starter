package in.virit.passkey.quarkus;

import in.virit.passkey.PasskeySettings;
import in.virit.passkey.ViewAccess;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The {@code passkey.*} properties; see {@link PasskeySettings} for what they mean.
 * {@code passkey.origin} goes to the WebAuthn extension, in this module's
 * {@code microprofile-config.properties}.
 */
@Singleton
class PasskeyConfig {

    @ConfigProperty(name = "passkey.enabled", defaultValue = "true")
    boolean enabled;

    @ConfigProperty(name = "passkey.open-registration", defaultValue = "false")
    boolean openRegistration;

    @ConfigProperty(name = "passkey.max-users", defaultValue = "500")
    int maxUsers;

    @ConfigProperty(name = "passkey.account-retention")
    Optional<Duration> accountRetention;

    @ConfigProperty(name = "passkey.default-access", defaultValue = "signed-in")
    ViewAccess.DefaultAccess defaultAccess;

    @ConfigProperty(name = "passkey.roles")
    Optional<List<String>> roles;

    @ConfigProperty(name = "passkey.app-name")
    Optional<String> appName;

    @ConfigProperty(name = "passkey.app-icon")
    Optional<String> appIcon;

    @ConfigProperty(name = "passkey.language")
    Optional<String> language;

    @ConfigProperty(name = "passkey.users-dir", defaultValue = "passkey-users")
    Path usersDir;

    @ConfigProperty(name = "passkey.setup-code")
    Optional<String> setupCode;

    @ConfigProperty(name = "quarkus.webauthn.origins")
    Optional<List<String>> origins;

    @ConfigProperty(name = "quarkus.http.port", defaultValue = "8080")
    int port;

    PasskeySettings settings() {
        return new PasskeySettings(enabled, openRegistration, maxUsers, accountRetention, defaultAccess,
                roles.orElseGet(List::of), appName, appIcon, language, usersDir,
                origins.map(List::getFirst).orElse("http://localhost:" + port), setupCode);
    }
}
