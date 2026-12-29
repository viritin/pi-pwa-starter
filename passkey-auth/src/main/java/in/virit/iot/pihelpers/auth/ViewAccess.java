package in.virit.iot.pihelpers.auth;

import com.vaadin.flow.router.AccessDeniedException;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.auth.AccessAnnotationChecker;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import in.virit.iot.pihelpers.auth.CurrentUser.AuthUser;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.lang.reflect.AnnotatedElement;
import java.security.Principal;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The gate in front of every view, driven by the standard annotations:
 * {@link AnonymousAllowed} for anyone, {@link PermitAll} for anyone signed in,
 * {@link RolesAllowed} for people with one of the roles and {@link DenyAll} for
 * nobody. A view without any of them follows {@code starter.auth.default-access}.
 * <p>
 * It listens to the navigation of each UI, so it also covers views outside the
 * application's layout. The application only asks {@link #inMenu} when it builds
 * its menu. With {@code starter.auth.enabled=false} the annotations are not
 * enforced; only the account views of this library, pointless then, are closed.
 */
@ApplicationScoped
public class ViewAccess {

    private static final Logger LOG = Logger.getLogger(ViewAccess.class);

    /** Who may open a view that carries no access annotation. */
    public enum DefaultAccess {
        SIGNED_IN, PUBLIC
    }

    private final AccessAnnotationChecker annotations = new AccessAnnotationChecker();

    @Inject
    AuthConfig auth;
    @Inject
    UserStore users;

    void install(@Observes ServiceInitEvent event) {
        event.getSource().addUIInitListener(init -> init.getUI().addBeforeEnterListener(this::beforeEnter));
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
     * Takes the request's identity; one whose account is gone has no roles.
     */
    public boolean hasRole(SecurityIdentity identity, String role) {
        return !auth.authEnabled() || identity != null && !identity.isAnonymous()
                && users.rolesFor(identity.getPrincipal().getName()).contains(role);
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

    private static boolean needsAccounts(Class<?> view) {
        return view == UsersView.class || view == AccountView.class;
    }

    private boolean isAnnotated(Class<?> view) {
        AnnotatedElement target = annotations.getSecurityTarget(view);
        return Stream.of(AnonymousAllowed.class, PermitAll.class, RolesAllowed.class, DenyAll.class)
                .anyMatch(target::isAnnotationPresent);
    }

    /**
     * Brings {@link CurrentUser} up to date. Who it is comes from the WebAuthn
     * identity, only resolvable on a real HTTP request (the initial load, and the
     * reload after sign-in and sign-out); over the {@code @Push} websocket the
     * session's user stays. What they may do is read from the store every time, so
     * changed roles and removed accounts take effect on the next navigation.
     */
    private void refreshCurrentUser() {
        Optional<String> username;
        try {
            SecurityIdentity identity = Arc.container().instance(SecurityIdentity.class).get();
            username = identity == null || identity.isAnonymous()
                    ? Optional.empty() : Optional.of(identity.getPrincipal().getName());
        } catch (RuntimeException e) {
            LOG.debug("No request-bound security identity available; keeping the session's user", e);
            username = CurrentUser.get().map(AuthUser::username);
        }
        // A sign-in cookie can outlive its account; without a user it counts as signed out
        username.flatMap(users::find).ifPresentOrElse(
                user -> CurrentUser.set(new AuthUser(user.username(), Set.copyOf(user.roles()))),
                CurrentUser::clear);
    }
}
