package in.virit.passkey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who gets to register a passkey, whatever the platform. */
class RegistrationTest {

    private UserStore users;
    private Path dir;

    @BeforeEach
    void freshStore(@TempDir Path dir) {
        this.dir = dir;
        users = new UserStore(dir, deleted -> {
        });
    }

    @Test
    void onlyOneBecomesTheFirstAdministrator() {
        var registration = registration(true, false);
        // Both were given a challenge before either answered
        registration.begin(named("ada"));
        registration.begin(named("eve"));

        assertTrue(registration.complete(named("ada"), credential("a")).isAdmin());
        assertThrows(Registration.RefusedException.class, () -> registration.complete(named("eve"), credential("e")));
        assertTrue(users.find("eve").isEmpty());
    }

    @Test
    void theFirstAdministratorNeedsTheSetupCode() {
        var registration = registration(true, false);
        for (String wrong : new String[]{null, "", "ABCD-1235"}) {
            var request = new Registration.Request(null, "eve", null, wrong);
            assertThrows(Registration.RefusedException.class, () -> registration.begin(request));
            assertThrows(Registration.RefusedException.class, () -> registration.complete(request, credential("e")));
        }
        // As typed by hand
        assertEquals("ada", registration.begin(new Registration.Request(null, "ada", null, " abcd1234")).username());
    }

    @Test
    void anInvitationIsForItsOwnAccountAndWorksOnce() {
        users.ensureUser("bob", "Bob", Set.of("user"));
        String token = users.createInvite("bob", "Bob", Set.of("user"), Duration.ofDays(1)).token();
        var registration = registration(true, false);
        var asSomeoneElse = new Registration.Request(token, "ada", "Ada", null);

        assertEquals("bob", registration.begin(asSomeoneElse).username());
        assertEquals("bob", registration.complete(asSomeoneElse, credential("b")).username());
        assertThrows(Registration.RefusedException.class,
                () -> registration.complete(asSomeoneElse, credential("again")));
    }

    @Test
    void aNameIsClaimedOnceWhateverItsCase() {
        var registration = registration(true, true);
        assertEquals(Set.of("user"), registration.complete(named("ada"), credential("a")).roles());
        assertThrows(Registration.RefusedException.class, () -> registration.begin(named("ADA")));
    }

    @Test
    void someNamesAreRefused() {
        var registration = registration(true, true);
        for (String name : new String[]{null, "", "../ada", "a b", "anonymousUser", "x".repeat(33)}) {
            assertThrows(Registration.RefusedException.class, () -> registration.begin(named(name)), name);
        }
    }

    @Test
    void theDisplayNameGivenWithTheChallengeIsKept() {
        var registration = registration(true, false);
        registration.begin(new Registration.Request(null, "ada", "Ada Lovelace", "ABCD-1234"));
        assertEquals("Ada Lovelace", registration.complete(named("ada"), credential("a")).displayName());
    }

    @Test
    void nobodyRegistersWhenSignInIsOff() {
        assertThrows(Registration.RefusedException.class, () -> registration(false, false).begin(named("ada")));
    }

    private Registration registration(boolean enabled, boolean open) {
        var settings = new PasskeySettings(enabled, open, 500, Optional.empty(),
                ViewAccess.DefaultAccess.SIGNED_IN, List.of(), "Test", dir,
                "http://localhost", Optional.of("ABCD-1234"));
        return new Registration(new AuthConfig(settings, users), users);
    }

    private static Registration.Request named(String username) {
        return new Registration.Request(null, username, null, "ABCD-1234");
    }

    private static Credential credential(String id) {
        return new Credential(id, new byte[]{1}, -7L, 0L, new UUID(0, 0), "Passkey", Instant.now(), null);
    }
}
