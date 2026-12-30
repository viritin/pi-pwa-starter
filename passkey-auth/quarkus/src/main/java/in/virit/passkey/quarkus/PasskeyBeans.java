package in.virit.passkey.quarkus;

import com.vaadin.flow.server.ServiceInitEvent;
import in.virit.passkey.AccountExpiry;
import in.virit.passkey.AppHeader;
import in.virit.passkey.AuthConfig;
import in.virit.passkey.PasskeyPlatform;
import in.virit.passkey.Registration;
import in.virit.passkey.SignInHeader;
import in.virit.passkey.UserStore;
import in.virit.passkey.ViewAccess;
import io.quarkus.arc.Arc;
import io.quarkus.arc.DefaultBean;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Disposes;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

/** The library's classes as CDI beans, and Quarkus as the {@link PasskeyPlatform}. */
@ApplicationScoped
public class PasskeyBeans {

    @Produces
    @Singleton
    UserStore userStore(PasskeyConfig config, Event<UserStore.UserDeleted> deleted) {
        return new UserStore(config.usersDir, deleted::fire);
    }

    @Produces
    @Singleton
    AuthConfig authConfig(PasskeyConfig config, UserStore users) {
        return new AuthConfig(config.settings(), users);
    }

    @Produces
    @Singleton
    Registration registration(AuthConfig auth, UserStore users) {
        return new Registration(auth, users);
    }

    @Produces
    @Singleton
    ViewAccess viewAccess(AuthConfig auth, UserStore users, PasskeyPlatform platform) {
        return new ViewAccess(auth, users, platform);
    }

    @Produces
    @Singleton
    AccountExpiry accountExpiry(AuthConfig auth, UserStore users) {
        return new AccountExpiry(auth, users);
    }

    @Produces
    @Singleton
    @DefaultBean
    SignInHeader signInHeader(PasskeyConfig config) {
        return new AppHeader(config.settings());
    }

    void stop(@Disposes AccountExpiry expiry) {
        expiry.close();
    }

    void start(@Observes StartupEvent event, AccountExpiry expiry, AuthConfig auth) {
        expiry.start();
        auth.announceSetup();
    }

    void guardViews(@Observes ServiceInitEvent event, ViewAccess access) {
        access.install(event);
    }

    @Singleton
    public static class QuarkusPlatform implements PasskeyPlatform {

        private static final Endpoints ENDPOINTS = new Endpoints("/q/webauthn/login-options-challenge", "GET",
                PasskeyRoutes.SIGN_IN_PATH, "/q/webauthn/logout");

        /** Known on a real HTTP request only, not over the websocket of {@code @Push}. */
        @Override
        public Visitor visitor() {
            try {
                SecurityIdentity identity = Arc.container().instance(SecurityIdentity.class).get();
                return identity == null || identity.isAnonymous()
                        ? new Visitor.Anonymous() : new Visitor.SignedIn(identity.getPrincipal().getName());
            } catch (RuntimeException e) {
                return new Visitor.Unknown();
            }
        }

        @Override
        public Endpoints endpoints() {
            return ENDPOINTS;
        }
    }
}
