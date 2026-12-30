package in.virit.passkey.spring;

import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.spring.security.UidlRedirectStrategy;
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;
import in.virit.passkey.AuthConfig;
import in.virit.passkey.Registration;
import in.virit.passkey.UnknownPasskeyException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.SimpleUrlLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.webauthn.authentication.PublicKeyCredentialRequestOptionsFilter;
import org.springframework.security.web.webauthn.authentication.WebAuthnAuthenticationFilter;
import org.springframework.security.web.webauthn.authentication.WebAuthnAuthenticationProvider;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * Passkey sign-in for a security filter chain, together with Vaadin's own
 * {@link VaadinSecurityConfigurer}. Used as such when the application defines no
 * chain. An application with rules of its own adds it to its chain:
 * <pre>{@code
 * @Bean
 * SecurityFilterChain chain(HttpSecurity http, PasskeySecurity passkeys) throws Exception {
 *     return http
 *             .authorizeHttpRequests(requests -> requests.requestMatchers("/api/public/**").permitAll())
 *             .with(passkeys, Customizer.withDefaults())
 *             .build();
 * }
 * }</pre>
 * Vaadin views are let through here and guarded by
 * {@link in.virit.passkey.ViewAccess} on navigation. Everything else needs a
 * sign-in, unless the application says otherwise.
 */
public class PasskeySecurity extends AbstractHttpConfigurer<PasskeySecurity, HttpSecurity> {

    private static final Logger LOG = LoggerFactory.getLogger(PasskeySecurity.class);

    static final String SIGN_IN_OPTIONS = "/webauthn/authenticate/options";
    static final String SIGN_IN = "/login/webauthn";
    static final String SIGN_OUT = "/passkey/sign-out";

    private final AuthConfig auth;
    private final Registration registration;
    private final RelyingParty relyingParty;
    private final StoredCredentials credentials;
    private final SignIns signIns;
    private final Supplier<VaadinService> vaadin;
    private final String appIcon;

    PasskeySecurity(AuthConfig auth, Registration registration, RelyingParty relyingParty,
                    StoredCredentials credentials, SignIns signIns, Supplier<VaadinService> vaadin,
                    String appIcon) {
        this.auth = auth;
        this.registration = registration;
        this.relyingParty = relyingParty;
        this.credentials = credentials;
        this.signIns = signIns;
        this.vaadin = vaadin;
        this.appIcon = appIcon;
    }

    @Override
    public void init(HttpSecurity http) {
        var paths = PathPatternRequestMatcher.withDefaults();
        if (!auth.authEnabled()) {
            http.authorizeHttpRequests(requests -> requests.requestMatchers(request -> true).permitAll());
            http.with(VaadinSecurityConfigurer.vaadin(), v -> v.enableNavigationAccessControl(false));
            return;
        }
        // The answers to a challenge are bound to this session and origin by the passkey itself
        RequestMatcher ceremony = new OrRequestMatcher(PasskeyRegistrationFilter.ENDPOINTS,
                paths.matcher(HttpMethod.POST, SIGN_IN_OPTIONS), paths.matcher(HttpMethod.POST, SIGN_IN));
        http.csrf(csrf -> csrf.ignoringRequestMatchers(ceremony));
        http.authorizeHttpRequests(requests -> requests
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(ceremony).permitAll()
                .requestMatchers(this::isView, this::isAppIcon).permitAll());
        http.logout(logout -> logout
                .logoutRequestMatcher(new OrRequestMatcher(
                        paths.matcher(HttpMethod.POST, "/logout"), paths.matcher(HttpMethod.GET, SIGN_OUT)))
                .logoutSuccessHandler(frontPage()));
        http.exceptionHandling(exceptions -> exceptions
                .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login"),
                        htmlPage())
                .defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        request -> true));
        // Vaadin's own default would deny the rest from everyone
        http.with(VaadinSecurityConfigurer.vaadin(), v -> v.enableNavigationAccessControl(false)
                .anyRequest(AuthorizeHttpRequestsConfigurer.AuthorizedUrl::authenticated));
    }

    @Override
    public void configure(HttpSecurity http) {
        if (!auth.authEnabled()) {
            return;
        }
        http.addFilterAfter(signIns, SecurityContextHolderFilter.class);
        http.addFilterAfter(new PasskeyRegistrationFilter(registration, relyingParty, credentials, signIns),
                LogoutFilter.class);
        http.addFilterBefore(new PublicKeyCredentialRequestOptionsFilter(relyingParty.signIn()),
                AuthorizationFilter.class);
        var signIn = new WebAuthnAuthenticationFilter();
        signIn.setAuthenticationManager(new ProviderManager(
                new WebAuthnAuthenticationProvider(relyingParty.signIn(), signIns)));
        signIn.setAuthenticationFailureHandler((request, response, failure) -> refuseSignIn(response, failure));
        signIn.setSessionAuthenticationStrategy(new ChangeSessionIdAuthenticationStrategy());
        http.addFilterBefore(signIn, BasicAuthenticationFilter.class);
    }

    /** Works also when the application signs out through Vaadin's {@code AuthenticationContext}. */
    private static LogoutSuccessHandler frontPage() {
        var handler = new SimpleUrlLogoutSuccessHandler();
        handler.setDefaultTargetUrl("/");
        handler.setRedirectStrategy(new UidlRedirectStrategy());
        return handler;
    }

    private static void refuseSignIn(HttpServletResponse response, Exception failure) throws IOException {
        boolean unknown = failure.getCause() instanceof UnknownPasskeyException;
        if (unknown) {
            LOG.info("Sign-in refused: {}", failure.getMessage());
        } else {
            LOG.warn("Sign-in refused: {}", failure.getMessage());
            LOG.debug("Sign-in refused", failure);
        }
        response.setStatus(unknown ? HttpServletResponse.SC_NOT_FOUND : HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(unknown ? failure.getMessage() : "Signing in failed.");
    }

    private static RequestMatcher htmlPage() {
        var html = new MediaTypeRequestMatcher(MediaType.TEXT_HTML);
        html.setUseEquals(true);
        return html;
    }

    /** The icon on the sign-in page, which people see before signing in. */
    private boolean isAppIcon(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod())
                && request.getRequestURI().equals(request.getContextPath() + appIcon);
    }

    private boolean isView(HttpServletRequest request) {
        VaadinService service = vaadin.get();
        if (service == null || !HttpMethod.GET.matches(request.getMethod())) {
            return false;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length()).replaceFirst("^/+", "");
        return service.getRouter().getRegistry().getNavigationRouteTarget(path).hasTarget();
    }
}
