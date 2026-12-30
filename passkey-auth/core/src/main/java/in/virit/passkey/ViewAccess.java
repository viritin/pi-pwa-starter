package in.virit.passkey;

import com.vaadin.flow.router.AccessDeniedException;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.auth.AccessAnnotationChecker;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import in.virit.passkey.CurrentUser.AuthUser;
import in.virit.passkey.PasskeyPlatform.Visitor;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;

import java.lang.reflect.AnnotatedElement;
import java.security.Principal;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The gate in front of every view, driven by the standard annotations:
 * {@link AnonymousAllowed} for anyone, {@link PermitAll} for anyone signed in,
 * {@link RolesAllowed} for people with one of the roles and {@link DenyAll} for
 * nobody. A view without any of them follows {@code passkey.default-access}.
 * <p>
 * It listens to the navigation of each UI, so it also covers views outside the
 * application's layout. The application only asks {@link #inMenu} when it builds
 * its menu. With {@code passkey.enabled=false} the annotations are not
 * enforced; only the account views of this library, pointless then, are closed.
 */
public class ViewAccess {

    /** Who may open a view that carries no access annotation. */
    public enum DefaultAccess {
        SIGNED_IN, PUBLIC
    }

    private final AccessAnnotationChecker annotations = new AccessAnnotationChecker();

    private final AuthConfig auth;
    private final UserStore users;
    private final PasskeyPlatform platform;

    public ViewAccess(AuthConfig auth, UserStore users, PasskeyPlatform platform) {
        this.auth = auth;
        this.users = users;
        this.platform = platform;
    }

    /** Starts guarding the application's UIs; called by the platform when Vaadin starts. */
    public void install(ServiceInitEvent event) {
        event.getSource().addUIInitListener(init -> {
            Texts.init(init.getUI(), auth.language());
            init.getUI().addBeforeEnterListener(this::beforeEnter);
        });
    }

    private void beforeEnter(BeforeEnterEvent event) {
        Class<?> view = event.getNavigationTarget();
        if (!auth.authEnabled()) {
            if (needsAccounts(view)) {
                event.rerouteTo("");
            }
            return;
        }
        refreshCurrentUser();
        if (event.isErrorEvent() || allowed(view)) {
            return;
        }
        if (CurrentUser.get().isEmpty()) {
            LoginView.rerouteToSignIn(event);
        } else {
            event.rerouteToError(AccessDeniedException.class);
        }
    }

    /** True when the current visitor may open the view. */
    public boolean allowed(Class<?> view) {
        if (!auth.authEnabled()) {
            return !needsAccounts(view);
        }
        Optional<AuthUser> user = CurrentUser.get();
        if (!isAnnotated(view)) {
            return auth.defaultAccess() == DefaultAccess.PUBLIC || user.isPresent();
        }
        Principal principal = user.map(u -> (Principal) u::username).orElse(null);
        return annotations.hasAccess(view, principal, role -> user.map(u -> u.hasRole(role)).orElse(false));
    }

    /**
     * True when the current visitor may do what needs an account: they are signed
     * in, or sign-in is not in use at all. For parts of a view that others see.
     */
    public boolean signedIn() {
        return hasRole(User.USER);
    }

    /**
     * True when the current visitor has the role, or sign-in is not in use at all.
     * Reads the roles as they are now, so ask when building the view and again when
     * carrying out the action.
     */
    public boolean hasRole(String role) {
        return !auth.authEnabled() || CurrentUser.get().map(AuthUser::username)
                .filter(name -> users.rolesFor(name).contains(role)).isPresent();
    }

    /**
     * The same for a plain HTTP request, such as a REST endpoint serving files that
     * a view shows: views are guarded by annotations, but their files need this.
     * Takes the principal of the request; one whose account is gone has no roles.
     */
    public boolean hasRole(Principal principal, String role) {
        return !auth.authEnabled() || principal != null && principal.getName() != null
                && users.rolesFor(principal.getName()).contains(role);
    }

    /**
     * True when the view belongs in the current visitor's menu: they may open it,
     * and of the sign-in pages only the one that makes sense now is offered.
     */
    public boolean inMenu(Class<?> view) {
        if (view == RegisterView.class) {
            return false; // only through an invitation link
        }
        if (view == LoginView.class) {
            return auth.authEnabled() && CurrentUser.get().isEmpty();
        }
        if (view == LogoutView.class) {
            return auth.authEnabled() && CurrentUser.get().isPresent();
        }
        return allowed(view);
    }

    /**
     * What a view is called in the menu: this library's views in the visitor's
     * language, any other as given.
     */
    public String menuText(Class<?> view, String defaultText) {
        String key = view == LoginView.class ? "menu.sign-in" : view == LogoutView.class ? "menu.sign-out"
                : view == UsersView.class ? "menu.users" : view == AccountView.class ? "menu.account" : null;
        return key == null ? defaultText : Texts.text(key);
    }

    private static boolean needsAccounts(Class<?> view) {
        return view == UsersView.class || view == AccountView.class;
    }

    private boolean isAnnotated(Class<?> view) {
        AnnotatedElement target = annotations.getSecurityTarget(view);
        return Stream.of(AnonymousAllowed.class, PermitAll.class, RolesAllowed.class, DenyAll.class)
                .anyMatch(target::isAnnotationPresent);
    }

    /**
     * Brings {@link CurrentUser} up to date. Who it is comes from the platform,
     * when it can tell; otherwise the session's user stays. What they may do is
     * read from the store every time, so changed roles and removed accounts take
     * effect on the next navigation.
     */
    private void refreshCurrentUser() {
        Optional<String> username = switch (platform.visitor()) {
            case Visitor.SignedIn(String name) -> Optional.of(name);
            case Visitor.Anonymous() -> Optional.empty();
            case Visitor.Unknown() -> CurrentUser.get().map(AuthUser::username);
        };
        // A sign-in can outlive its account; without a user it counts as signed out
        username.flatMap(users::find).ifPresentOrElse(
                user -> CurrentUser.set(new AuthUser(user.username(), Set.copyOf(user.roles()))),
                CurrentUser::clear);
    }
}
