package in.virit.iot.pihelpers.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A public demo's accounts go once their first passkey is older than the retention. */
class AccountExpiryTest {

    @Test
    void removesAccountsPastTheRetentionOnly(@TempDir Path dir) {
        var users = new UserStore();
        users.usersDir = dir.toString();
        users.load();
        var auth = new AuthConfig();
        auth.accountRetention = Optional.of(Duration.ofDays(7));
        var expiry = new AccountExpiry();
        expiry.auth = auth;
        expiry.users = users;

        users.createIfAbsent("old", "Old", Set.of("user"));
        users.addCredential("old", credential("c-old", Instant.now().minus(Duration.ofDays(8))));
        users.createIfAbsent("new", "New", Set.of("user"));
        users.addCredential("new", credential("c-new", Instant.now().minus(Duration.ofDays(1))));
        users.ensureUser("invited", "Invited", Set.of("user")); // no passkey yet: no age

        expiry.removeExpired();

        assertFalse(users.find("old").isPresent());
        assertTrue(users.find("new").isPresent());
        assertTrue(users.find("invited").isPresent());
        assertEquals(Optional.of(users.find("new").orElseThrow().credentials().getFirst().createdAt()
                .plus(Duration.ofDays(7))), expiry.expiresAt(users.find("new").orElseThrow()));
    }

    @Test
    void aNameCanBeClaimedOnce(@TempDir Path dir) {
        var users = new UserStore();
        users.usersDir = dir.toString();
        users.load();
        assertTrue(users.createIfAbsent("ada", "Ada", Set.of("user")));
        assertFalse(users.createIfAbsent("ada", "Someone else", Set.of("user")));
        assertEquals("Ada", users.find("ada").orElseThrow().displayName());
    }

    private static Credential credential(String id, Instant createdAt) {
        return new Credential(id, new byte[]{1, 2, 3, 4}, -7L, 0L,
                UUID.fromString("00000000-0000-0000-0000-000000000000"), "Passkey", createdAt);
    }
}
