package in.virit.passkey;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The library's settings, read by the platform from its {@code passkey.*} properties.
 *
 * @param enabled          the single on/off switch
 * @param openRegistration anyone may create an account, always as an ordinary user
 * @param maxUsers         cap on accounts created through open registration
 * @param accountRetention how long an account lives, counted from its first passkey; empty keeps accounts
 * @param defaultAccess    who may open a view without an access annotation, see {@link ViewAccess}
 * @param roles            the application's own roles, offered in the Users view next to administrator
 * @param appName          the application's name, used in invitations
 * @param usersDir         where users, passkeys and invitations are stored
 */
public record PasskeySettings(boolean enabled, boolean openRegistration, int maxUsers,
                              Optional<Duration> accountRetention, ViewAccess.DefaultAccess defaultAccess,
                              List<String> roles, String appName, Path usersDir) {
}
