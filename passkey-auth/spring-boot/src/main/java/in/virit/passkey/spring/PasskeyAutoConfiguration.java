package in.virit.passkey.spring;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.router.RouteConfiguration;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.spring.SpringSecurityAutoConfiguration;
import in.virit.passkey.AccountExpiry;
import in.virit.passkey.AccountView;
import in.virit.passkey.AppHeader;
import in.virit.passkey.AuthConfig;
import in.virit.passkey.LoginView;
import in.virit.passkey.LogoutView;
import in.virit.passkey.PasskeyPlatform;
import in.virit.passkey.RegisterView;
import in.virit.passkey.Registration;
import in.virit.passkey.SignInHeader;
import in.virit.passkey.UserStore;
import in.virit.passkey.UsersView;
import in.virit.passkey.ViewAccess;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

/**
 * Passkey sign-in for a Vaadin application by adding the dependency: the library's
 * classes as beans, its views as routes, and Spring Security set up to use them.
 */
@AutoConfiguration(after = SpringSecurityAutoConfiguration.class, beforeName = {
        "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration"})
@EnableWebSecurity
@EnableConfigurationProperties(PasskeyProperties.class)
public class PasskeyAutoConfiguration {

    private static final List<Class<? extends Component>> VIEWS = List.of(LoginView.class, LogoutView.class,
            RegisterView.class, AccountView.class, UsersView.class);

    @Bean
    UserStore passkeyUserStore(PasskeyProperties properties, ApplicationEventPublisher events) {
        return new UserStore(properties.usersDir(), events::publishEvent);
    }

    @Bean
    AuthConfig passkeyAuthConfig(PasskeyProperties properties, UserStore users) {
        return new AuthConfig(properties.settings(), users);
    }

    @Bean
    Registration passkeyRegistration(AuthConfig auth, UserStore users) {
        return new Registration(auth, users);
    }

    @Bean
    ViewAccess passkeyViewAccess(AuthConfig auth, UserStore users, PasskeyPlatform platform) {
        return new ViewAccess(auth, users, platform);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    AccountExpiry passkeyAccountExpiry(AuthConfig auth, UserStore users) {
        return new AccountExpiry(auth, users);
    }

    @Bean
    ApplicationListener<ApplicationReadyEvent> passkeySetupAnnouncement(AuthConfig auth) {
        return ready -> auth.announceSetup();
    }

    @Bean
    @ConditionalOnMissingBean
    SignInHeader passkeySignInHeader(PasskeyProperties properties) {
        return new AppHeader(properties.settings());
    }

    @Bean
    PasskeyPlatform passkeyPlatform() {
        return new SpringPlatform();
    }

    @Bean
    SignIns passkeySignIns(UserStore users) {
        return new SignIns(users);
    }

    /** The filter belongs to the security filter chain only. */
    @Bean
    FilterRegistrationBean<SignIns> passkeySignInsRegistration(SignIns signIns) {
        var registration = new FilterRegistrationBean<>(signIns);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    VaadinSetup passkeyVaadinSetup(ViewAccess access) {
        return new VaadinSetup(access);
    }

    @Bean
    PasskeySecurity passkeySecurity(PasskeyProperties properties, AuthConfig auth, Registration registration,
                                    UserStore users, SignIns signIns, VaadinSetup vaadin) {
        var credentials = new StoredCredentials(users);
        return new PasskeySecurity(auth, registration, new RelyingParty(properties, credentials, new StoredCredentials.ForSignIn(users)),
                credentials, signIns, vaadin::service, properties.appIcon());
    }

    @Bean
    @ConditionalOnMissingBean
    SecurityFilterChain passkeySecurityFilterChain(HttpSecurity http, PasskeySecurity passkeys) throws Exception {
        return http.with(passkeys, Customizer.withDefaults()).build();
    }

    /** Adds the library's views, which are outside the packages Vaadin scans, and starts guarding all views. */
    static class VaadinSetup implements VaadinServiceInitListener {

        private final transient ViewAccess access;
        private transient volatile VaadinService service;

        VaadinSetup(ViewAccess access) {
            this.access = access;
        }

        @Override
        public void serviceInit(ServiceInitEvent event) {
            var routes = RouteConfiguration.forApplicationScope();
            VIEWS.stream().filter(view -> !routes.isRouteRegistered(view)).forEach(routes::setAnnotatedRoute);
            access.install(event);
            service = event.getSource();
        }

        VaadinService service() {
            return service;
        }
    }

    static class SpringPlatform implements PasskeyPlatform {

        private static final Endpoints ENDPOINTS = new Endpoints(PasskeySecurity.SIGN_IN_OPTIONS, "POST",
                PasskeySecurity.SIGN_IN, PasskeySecurity.SIGN_OUT);

        private final AuthenticationTrustResolverImpl trust = new AuthenticationTrustResolverImpl();

        /** Vaadin keeps the security context at hand over a websocket too. */
        @Override
        public Visitor visitor() {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            return trust.isAuthenticated(authentication)
                    ? new Visitor.SignedIn(authentication.getName()) : new Visitor.Anonymous();
        }

        @Override
        public Endpoints endpoints() {
            return ENDPOINTS;
        }
    }
}
