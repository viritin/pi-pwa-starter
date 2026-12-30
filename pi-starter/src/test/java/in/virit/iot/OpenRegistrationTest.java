package in.virit.iot;

import in.virit.passkey.Registration;
import in.virit.passkey.UserStore;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The demo's open registration on the server side: a free name gets a challenge;
 * a taken or malformed name, or a full demo, is refused. The browser half of the
 * ceremony is out of scope here.
 */
@QuarkusTest
@TestProfile(OpenRegistrationTest.OpenRegistration.class)
class OpenRegistrationTest {

    @TestHTTPResource
    URI root;

    @Inject
    UserStore users;

    @Test
    void freeNamesOnlyAndOnlyWhileThereIsRoom() throws Exception {
        var free = options("visitor");
        assertEquals(200, free.statusCode());
        assertTrue(free.body().contains("challenge"), free.body());

        users.createIfAbsent("taken", "Taken", Set.of("user"));
        var taken = options("taken");
        assertEquals(400, taken.statusCode());
        assertTrue(taken.body().contains("taken"), taken.body());

        assertEquals(400, options("no%20spaces").statusCode());

        users.createIfAbsent("second", "Second", Set.of("user")); // max-users is 2
        var full = options("visitor");
        assertEquals(400, full.statusCode());
        assertTrue(full.body().contains("no room for more accounts"), full.body());
    }

    private HttpResponse<String> options(String username) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(root.resolve(
                            Registration.OPTIONS_PATH + "?username=" + username)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    public static class OpenRegistration implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "starter.auth.enabled", "true",
                    "starter.auth.open-registration", "true",
                    "starter.auth.max-users", "2",
                    "starter.users-dir", "target/test-users-open-" + System.nanoTime());
        }
    }
}
