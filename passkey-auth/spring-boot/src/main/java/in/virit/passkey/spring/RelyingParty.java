package in.virit.passkey.spring;

import in.virit.passkey.Registration.Account;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialParameters;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialCreationOptionsRequest;
import org.springframework.security.web.webauthn.management.WebAuthnRelyingPartyOperations;
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations;

import java.net.URI;
import java.util.List;
import java.util.Set;

/** Spring Security's WebAuthn operations for this application's address and users. */
class RelyingParty {

    private final String origin;
    private final PublicKeyCredentialRpEntity entity;
    private final StoredCredentials credentials;
    private final WebAuthnRelyingPartyOperations operations;
    private final WebAuthnRelyingPartyOperations signIn;

    RelyingParty(PasskeyProperties properties, StoredCredentials credentials, StoredCredentials forSignIn) {
        URI address = URI.create(properties.origin());
        if (address.getHost() == null) {
            throw new IllegalArgumentException("passkey.origin must be an address such as https://app.example.org, not "
                    + properties.origin());
        }
        // As browsers send it: no path, not even a slash
        this.origin = address.getScheme() + "://" + address.getAuthority();
        this.entity = PublicKeyCredentialRpEntity.builder()
                .id(address.getHost()).name(properties.appName() == null ? address.getHost() : properties.appName()).build();
        this.credentials = credentials;
        this.operations = newOperations(credentials);
        this.signIn = newOperations(forSignIn);
    }

    private Webauthn4JRelyingPartyOperations newOperations(StoredCredentials credentials) {
        return new Webauthn4JRelyingPartyOperations(credentials.entities(), credentials, entity, Set.of(origin));
    }

    /** For registering. */
    WebAuthnRelyingPartyOperations operations() {
        return operations;
    }

    WebAuthnRelyingPartyOperations signIn() {
        return signIn;
    }

    /**
     * A challenge for someone who has no way to sign in yet. Spring Security creates
     * these for a signed-in user only, so it is given the account that
     * {@link in.virit.passkey.Registration} let in; nobody gets signed in by this.
     */
    PublicKeyCredentialCreationOptions creationOptions(Account account) {
        var forAccount = newOperations(credentials);
        forAccount.setCustomizeCreationOptions(options -> options
                // A random id for the authenticator to keep, which tells nothing about the person
                .user(ImmutablePublicKeyCredentialUserEntity.builder()
                        .id(Bytes.random()).name(account.username()).displayName(account.displayName()).build())
                // Not EdDSA: Quarkus cannot read such a key back, and the files are to work there too
                .pubKeyCredParams(PublicKeyCredentialParameters.ES256, PublicKeyCredentialParameters.RS256));
        return forAccount.createPublicKeyCredentialCreationOptions(
                new ImmutablePublicKeyCredentialCreationOptionsRequest(
                        UsernamePasswordAuthenticationToken.authenticated(account.username(), null, List.of())));
    }
}
