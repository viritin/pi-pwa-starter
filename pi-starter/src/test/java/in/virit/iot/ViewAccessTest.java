package in.virit.iot;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.router.HasErrorParameter;
import in.virit.iot.access.OperatorView;
import in.virit.iot.access.UnannotatedView;
import in.virit.iot.pihelpers.auth.AccountView;
import in.virit.iot.pihelpers.auth.Credential;
import in.virit.iot.pihelpers.auth.LoginView;
import in.virit.iot.pihelpers.auth.PasskeyRoutes;
import in.virit.iot.pihelpers.auth.User;
import in.virit.iot.pihelpers.auth.UserStore;
import in.virit.iot.pihelpers.auth.UsersView;
import in.virit.iot.pihelpers.auth.ViewAccess;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Access by annotation and role, and an administrator handing out the roles. */
@QuarkusTest
@TestProfile(ViewAccessTest.InviteOnly.class)
class ViewAccessTest extends ViewTest {

    @Inject
    UserStore users;
    @Inject
    ViewAccess access;
    @TestHTTPResource
    URI root;

    @Override
    protected Set<String> scanPackages() {
        return Set.of(TopLayout.class.getPackageName(), LoginView.class.getPackageName());
    }

    @BeforeEach
    void people() {
        person("ada", Set.of("admin", "user"));
        users.delete("eve"); // left by a test that needs a second administrator
        person("bob", Set.of("user"));
    }

    private void person(String name, Set<String> roles) {
        users.ensureUser(name, name, roles);
        if (users.find(name).orElseThrow().credentials().isEmpty()) {
            users.addCredential(name, new Credential("cred-" + name, new byte[]{1}, -7L, 0L,
                    new UUID(0, 0), "Passkey", Instant.now()));
        }
    }

    private void assertOpens(Class<?> expected, Class<? extends com.vaadin.flow.component.Component> asked) {
        UI.getCurrent().navigate(asked);
        assertInstanceOf(expected, getCurrentView());
    }

    @Test
    void aStrangerIsSentToSignIn() {
        assertOpens(LoginView.class, UnannotatedView.class);
        assertOpens(LoginView.class, OperatorView.class);
        assertOpens(LoginView.class, UsersView.class);
        assertTrue(access.inMenu(LoginView.class));
        assertFalse(access.signedIn());
        assertFalse(access.inMenu(UsersView.class));
    }

    @Test
    @TestSecurity(user = "bob")
    void rolesDecideAndChangesApplyOnTheNextNavigation() {
        assertOpens(UnannotatedView.class, UnannotatedView.class);
        assertOpens(AccountView.class, AccountView.class);
        assertOpens(HasErrorParameter.class, UsersView.class);
        assertOpens(HasErrorParameter.class, OperatorView.class);
        assertFalse(access.inMenu(OperatorView.class));
        assertTrue(access.signedIn());
        assertFalse(access.hasRole("operator"));

        users.updateProfile("bob", "bob", Set.of("user", "operator"));
        assertTrue(access.hasRole("operator"), "without navigating first");
        assertOpens(OperatorView.class, OperatorView.class);
        assertTrue(access.inMenu(OperatorView.class));
        assertFalse(access.inMenu(LoginView.class));
    }

    @Test
    @TestSecurity(user = "gone")
    void aSignInCookieWithoutAnAccountIsNotSignedIn() {
        assertOpens(LoginView.class, UnannotatedView.class);
    }

    @Test
    @TestSecurity(user = "ada", roles = {"admin", "user"})
    void anAdministratorHandsOutRoles() {
        assertOpens(UsersView.class, UsersView.class);
        editUser("bob");
        rolePicker().setValue(Set.of("admin", "operator"));
        test(find(Button.class).withText("Save").single()).click();
        assertEquals(Set.of("admin", "operator", "user"), users.find("bob").orElseThrow().roles());
    }

    @Test
    @TestSecurity(user = "ada", roles = {"admin", "user"})
    void theOnlyAdministratorCannotStepDown() {
        assertOpens(UsersView.class, UsersView.class);
        editUser("ada");
        rolePicker().setValue(Set.of());
        test(find(Button.class).withText("Save").single()).click();
        assertTrue(users.find("ada").orElseThrow().isAdmin());
    }

    @Test
    @TestSecurity(user = "ada", roles = {"admin", "user"})
    void someoneDemotedWithTheViewOpenCanChangeNothing() {
        assertOpens(UsersView.class, UsersView.class);
        editUser("bob");
        person("eve", Set.of("admin", "user"));
        users.updateProfile("ada", "ada", Set.of("user"));
        rolePicker().setValue(Set.of("operator"));
        test(find(Button.class).withText("Save").single()).click();
        assertEquals(Set.of("user"), users.find("bob").orElseThrow().roles());
    }

    /** Without open registration the link an administrator hands out is the only way in. */
    @Test
    void onlyAnInvitationRegisters() throws Exception {
        assertEquals(400, registrationOptions("?username=stranger"));
        users.ensureUser("invited", "Invited", Set.of("user"));
        var invite = users.createInvite("invited", "Invited", Set.of("user"), Duration.ofDays(1));
        assertEquals(200, registrationOptions("/" + invite.token()));
        users.consumeInvite(invite.token());
        assertEquals(400, registrationOptions("/" + invite.token()));
    }

    private int registrationOptions(String suffix) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(root.resolve(PasskeyRoutes.OPTIONS_PATH + suffix)).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode();
        }
    }

    @SuppressWarnings("unchecked")
    private void editUser(String name) {
        Grid<User> grid = find(Grid.class).single();
        int row = grid.getListDataView().getItems().map(User::username).toList().indexOf(name);
        var actions = test(grid).getCellComponent(row,
                (int) grid.getColumns().stream().filter(Grid.Column::isVisible).count() - 1);
        var edit = actions.getChildren().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getAriaLabel().orElse("").equals("Edit " + name)).findFirst().orElseThrow();
        test(edit).click();
    }

    @SuppressWarnings("unchecked")
    private CheckboxGroup<String> rolePicker() {
        return find(CheckboxGroup.class).all().stream()
                .filter(group -> group.findAncestor(com.vaadin.flow.component.dialog.Dialog.class) != null)
                .findFirst().orElseThrow();
    }

    public static class InviteOnly implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "starter.auth.enabled", "true",
                    "starter.auth.default-access", "signed-in",
                    "starter.auth.roles", "operator,viewer",
                    "starter.users-dir", "target/test-users-access-" + System.nanoTime());
        }
    }
}
