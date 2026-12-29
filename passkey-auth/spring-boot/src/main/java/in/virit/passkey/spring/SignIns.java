package in.virit.passkey.spring;

import in.virit.passkey.User;
import in.virit.passkey.UserStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.webauthn.authentication.WebAuthnAuthentication;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/**
 * The users as Spring Security knows them. A session keeps the authorities it was
 * signed in with, so the filter brings them up to date on each request: roles
 * changed or an account removed takes effect at once, in the application's own
 * endpoints too.
 */
class SignIns extends OncePerRequestFilter implements UserDetailsService {

    private final UserStore users;

    SignIns(UserStore users) {
        this.users = users;
    }

    /** For Spring Security's passkey sign-in. There is no password, and an empty one matches nothing. */
    @Override
    public UserDetails loadUserByUsername(String username) {
        User user = users.find(username).orElseThrow(() -> new UsernameNotFoundException(username));
        return new org.springframework.security.core.userdetails.User(username, "", roles(user).toList());
    }

    Authentication authentication(User user) {
        Collection<GrantedAuthority> authorities = Stream.concat(roles(user),
                Stream.of(FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.WEBAUTHN_AUTHORITY))).toList();
        return new WebAuthnAuthentication(StoredCredentials.entity(user.username(), user.displayName()), authorities);
    }

    private static Stream<GrantedAuthority> roles(User user) {
        return user.roles().stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof WebAuthnAuthentication signedIn) {
            var user = users.find(signedIn.getName());
            if (user.isEmpty()) {
                setAuthentication(null);
                request.getSession().removeAttribute(
                        HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
            } else if (!hasRolesOf(signedIn, user.get())) {
                setAuthentication(authentication(user.get()));
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean hasRolesOf(Authentication signedIn, User user) {
        List<String> now = roles(user).map(GrantedAuthority::getAuthority).sorted().toList();
        return signedIn.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith("ROLE_")).sorted().toList().equals(now);
    }

    private static void setAuthentication(Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
