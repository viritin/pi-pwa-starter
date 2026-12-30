package in.virit.passkey.spring;

import in.virit.passkey.PasskeySettings;
import in.virit.passkey.ViewAccess;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The {@code passkey.*} properties; see {@link PasskeySettings} for what they mean.
 *
 * @param origin the public address, such as {@code https://app.example.org}. Passkeys
 *               belong to its host name. The default is for development.
 */
@ConfigurationProperties("passkey")
public record PasskeyProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("false") boolean openRegistration,
        @DefaultValue("500") int maxUsers,
        Duration accountRetention,
        @DefaultValue("signed-in") ViewAccess.DefaultAccess defaultAccess,
        @DefaultValue List<String> roles,
        String appName,
        String appIcon,
        String language,
        @DefaultValue("passkey-users") Path usersDir,
        @DefaultValue("http://localhost:${server.port:8080}") String origin,
        String setupCode) {

    PasskeySettings settings() {
        return new PasskeySettings(enabled, openRegistration, maxUsers, Optional.ofNullable(accountRetention),
                defaultAccess, roles, Optional.ofNullable(appName), Optional.ofNullable(appIcon),
                Optional.ofNullable(language), usersDir, origin, Optional.ofNullable(setupCode));
    }
}
