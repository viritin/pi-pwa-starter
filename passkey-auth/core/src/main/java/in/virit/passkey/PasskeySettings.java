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
 * @param appName          the application's name, for the sign-in pages and invitations
 * @param appIcon          the application's icon for the sign-in pages: an address, or one of Vaadin's icons
 *                         as {@code vaadin:book}
 * @param language         the language of this library's texts, such as {@code fi}, or {@code ui} for that of
 *                         the UI; empty to find it out, see {@link Texts}
 * @param usersDir         where users, passkeys and invitations are stored
 * @param origin           the application's public address, for telling where to register
 * @param setupCode        what the first administrator is asked for; empty for a new one in the log at each start
 */
public record PasskeySettings(boolean enabled, boolean openRegistration, int maxUsers,
                              Optional<Duration> accountRetention, ViewAccess.DefaultAccess defaultAccess,
                              List<String> roles, Optional<String> appName, Optional<String> appIcon,
                              Optional<String> language, Path usersDir,
                              String origin, Optional<String> setupCode) {
}
