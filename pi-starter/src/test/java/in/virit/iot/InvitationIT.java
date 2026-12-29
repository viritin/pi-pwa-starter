package in.virit.iot;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Accounts by invitation only, from real browsers: the first administrator enrolls,
 * creates a user, and the single-use link lets that person set up a passkey on
 * their own device. The administrator then changes their roles, which shows in
 * their menu on the next page load.
 */
@QuarkusIntegrationTest
@TestProfile(InvitationIT.InviteOnly.class)
class InvitationIT {

    @TestHTTPResource
    URI baseUri;

    @Test
    void inviteEnrollAndPromote() {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch()) {
            Page admin = newDevice(browser);
            admin.navigate(url("login"));
            admin.locator("#first-admin-setup-code input").fill("TEST-CODE");
            admin.locator("#first-admin-username input").fill("ada");
            admin.locator("#first-admin-create").click();
            assertThat(link(admin, "Sign out")).isVisible();

            admin.navigate(url("users"));
            admin.getByLabel("Username").fill("bob");
            button(admin, "Create user & invite link").click();
            String invitation = admin.locator("vaadin-dialog input[readonly]").inputValue();
            // This browser has no share sheet, so only copying is offered
            assertThat(button(admin, "Share")).isHidden();
            admin.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
            button(admin, "Copy").click();
            assertThat(admin.getByText("Link copied")).isVisible();
            assertEquals(invitation, admin.evaluate("navigator.clipboard.readText()"));
            button(admin, "Close").click();

            // Nobody gets in without the link
            Page stranger = newDevice(browser);
            stranger.navigate(url("login"));
            assertThat(stranger.locator("#sign-in-passkey")).isVisible();
            assertThat(stranger.locator("#sign-up-create")).hasCount(0);

            Page invited = newDevice(browser);
            invited.navigate(invitation);
            button(invited, "Create my passkey").click();
            assertThat(link(invited, "Sign out")).isVisible();
            assertThat(link(invited, "Users")).hasCount(0);

            stranger.navigate(invitation);
            assertThat(stranger.getByText("Link not valid")).isVisible();

            admin.reload();
            button(admin, "Edit bob").click();
            admin.locator("vaadin-dialog").getByLabel("Administrator").check();
            button(admin, "Save").click();
            assertThat(button(admin, "Save")).hasCount(0);

            invited.reload();
            assertThat(link(invited, "Users")).isVisible();

            // With a share sheet (a stand-in here) the link goes there
            admin.addInitScript("navigator.share = async data => { window.shared = data.url; }; navigator.canShare = () => true;");
            admin.reload();
            button(admin, "Invite link").first().click();
            String shared = admin.locator("vaadin-dialog input[readonly]").inputValue();
            button(admin, "Share").click();
            admin.waitForFunction("window.shared");
            assertEquals(shared, admin.evaluate("window.shared"));
        }
    }

    private Page newDevice(Browser browser) {
        BrowserContext context = browser.newContext();
        Page page = context.newPage();
        page.setDefaultTimeout(20_000);
        PasskeyLoginIT.addVirtualAuthenticator(context, page);
        return page;
    }

    private String url(String path) {
        return baseUri.resolve(path).toString();
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    public static class InviteOnly implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "starter.auth.enabled", "true",
                    "starter.auth.setup-code", "TEST-CODE",
                    "starter.auth.open-registration", "false",
                    "starter.auth.roles", "operator,viewer",
                    "starter.demo.intro", "false",
                    "starter.users-dir", "target/it-users-invite-" + System.currentTimeMillis(),
                    "quarkus.http.test-port", "8081",
                    "quarkus.webauthn.relying-party.id", "localhost",
                    "quarkus.webauthn.origins", "http://localhost:8081");
        }
    }
}
