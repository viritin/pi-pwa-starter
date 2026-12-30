package in.virit.passkey.quarkus;

import in.virit.passkey.Credential;
import in.virit.passkey.UnknownPasskeyException;
import in.virit.passkey.UserStore;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord.RequiredPersistedData;
import io.quarkus.security.webauthn.WebAuthnUserProvider;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Set;

/**
 * Lets the Quarkus WebAuthn extension look up passkeys and roles in the
 * {@link UserStore}. Passkeys are added by {@link PasskeyRoutes}, not through here.
 * <p>
 * {@code @Blocking} makes the extension run the {@link Uni}-returning methods on a
 * worker thread, so writing the counter never blocks the event loop.
 * {@link #getRoles} is called on the event loop, and served from memory.
 */
@ApplicationScoped
@Blocking
public class StoredCredentials implements WebAuthnUserProvider {

    @Inject
    UserStore users;

    @Override
    public Uni<List<WebAuthnCredentialRecord>> findByUsername(String username) {
        return Uni.createFrom().item(() -> users.find(username)
                .map(user -> user.credentials().stream().map(c -> record(username, c)).toList())
                .orElseGet(List::of));
    }

    @Override
    public Uni<WebAuthnCredentialRecord> findByCredentialId(String credentialId) {
        return Uni.createFrom().item(() -> users.findByCredentialId(credentialId)
                .map(located -> record(located.username(), located.credential()))
                .orElseThrow(UnknownPasskeyException::new));
    }

    @Override
    public Uni<Void> store(WebAuthnCredentialRecord credentialRecord) {
        return Uni.createFrom().failure(new UnsupportedOperationException(
                "Passkeys are registered only through " + PasskeyRoutes.class.getSimpleName()));
    }

    @Override
    public Uni<Void> update(String credentialId, long counter) {
        return Uni.createFrom().item(() -> {
            users.updateCounter(credentialId, counter);
            return null;
        });
    }

    @Override
    public Set<String> getRoles(String username) {
        return users.rolesFor(username);
    }

    private static WebAuthnCredentialRecord record(String username, Credential c) {
        return WebAuthnCredentialRecord.fromRequiredPersistedData(new RequiredPersistedData(
                username, c.credentialId(), c.aaguid(), c.publicKey(), c.publicKeyAlgorithm(), c.counter()));
    }
}
