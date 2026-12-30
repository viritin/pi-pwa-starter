package in.virit.passkey.spring;

import in.virit.passkey.RefusedException;
import in.virit.passkey.Registration;
import in.virit.passkey.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey;
import org.springframework.security.web.webauthn.registration.HttpSessionPublicKeyCredentialCreationOptionsRepository;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * The registration endpoints, open only to those {@link Registration} lets in.
 * Spring Security's own ones are for adding a passkey to an account one is already
 * signed in to; here the passkey is what the account starts with.
 */
class PasskeyRegistrationFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(PasskeyRegistrationFilter.class);

    private static final RequestMatcher OPTIONS = matcher(HttpMethod.GET, Registration.OPTIONS_PATH);
    private static final RequestMatcher REGISTER = matcher(HttpMethod.POST, Registration.REGISTER_PATH);
    static final RequestMatcher ENDPOINTS = new OrRequestMatcher(OPTIONS, REGISTER);

    private final Registration registration;
    private final RelyingParty relyingParty;
    private final StoredCredentials credentials;
    private final SignIns signIns;
    private final JsonMapper json = JsonMapper.builder().addModule(new WebauthnJacksonModule()).build();
    private final HttpSessionPublicKeyCredentialCreationOptionsRepository challenges =
            new HttpSessionPublicKeyCredentialCreationOptionsRepository();
    private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    PasskeyRegistrationFilter(Registration registration, RelyingParty relyingParty,
                              StoredCredentials credentials, SignIns signIns) {
        this.registration = registration;
        this.relyingParty = relyingParty;
        this.credentials = credentials;
        this.signIns = signIns;
    }

    private static RequestMatcher matcher(HttpMethod method, String path) {
        var paths = PathPatternRequestMatcher.withDefaults();
        return new OrRequestMatcher(paths.matcher(method, path), paths.matcher(method, path + "/{token}"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean options = OPTIONS.matches(request);
        if (!options && !REGISTER.matches(request)) {
            chain.doFilter(request, response);
            return;
        }
        try {
            if (options) {
                sendOptions(request, response);
            } else {
                register(request, response);
            }
        } catch (RuntimeException e) {
            // Only our own reasons are told; what went wrong with a credential goes to the log
            LOG.debug("Passkey registration refused", e);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write(e instanceof RefusedException
                    ? e.getMessage() : "Registration failed.");
        }
    }

    private void sendOptions(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var options = relyingParty.creationOptions(registration.begin(request(request)));
        challenges.save(request, response, options);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), options);
    }

    private void register(HttpServletRequest request, HttpServletResponse response) throws IOException {
        PublicKeyCredentialCreationOptions options = challenges.load(request);
        // One answer for each challenge
        challenges.save(request, response, null);
        var asked = request(request);
        if (options == null || !registration.begin(asked).username().equals(options.getUser().getName())) {
            throw new IllegalArgumentException("No challenge was given for this registration");
        }
        PublicKeyCredential<AuthenticatorAttestationResponse> answer =
                json.readValue(request.getInputStream(), new TypeReference<>() {
                });
        var verified = relyingParty.operations().registerCredential(
                new ImmutableRelyingPartyRegistrationRequest(options, new RelyingPartyPublicKey(answer, "Passkey")));
        signIn(registration.complete(asked, credentials.credential(verified)), request, response);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private void signIn(User user, HttpServletRequest request, HttpServletResponse response) {
        request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(signIns.authentication(user));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    private static Registration.Request request(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String base = path.startsWith(Registration.OPTIONS_PATH) ? Registration.OPTIONS_PATH : Registration.REGISTER_PATH;
        String token = path.length() > base.length() + 1 ? path.substring(base.length() + 1) : null;
        return new Registration.Request(token, request.getParameter("username"), request.getParameter("displayName"),
                request.getHeader(Registration.SETUP_CODE_HEADER));
    }
}
