package in.virit.passkey.spring;

import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import in.virit.passkey.Credential;
import in.virit.passkey.UnknownPasskeyException;
import in.virit.passkey.UserStore;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Lets Spring Security look up users and passkeys in the {@link UserStore}. Its
 * user ids are the usernames; they stay on the server, as {@link PasskeyRegistrationFilter}
 * gives authenticators a random one. Passkeys are added by that filter, not
 * through here: saving only updates the counter of a known one.
 */
class StoredCredentials implements UserCredentialRepository {

    private final ObjectConverter converter = new ObjectConverter();
    private final UserStore users;
    private final Users entities = new Users();

    StoredCredentials(UserStore users) {
        this.users = users;
    }

    Users entities() {
        return entities;
    }

    @Override
    public void save(CredentialRecord record) {
        users.updateCounter(record.getCredentialId().toBase64UrlString(), record.getSignatureCount());
    }

    @Override
    public CredentialRecord findByCredentialId(Bytes credentialId) {
        return users.findByCredentialId(credentialId.toBase64UrlString())
                .filter(located -> located.credential().attestationObject() != null)
                .map(located -> record(located.username(), located.credential()))
                .orElse(null);
    }

    @Override
    public List<CredentialRecord> findByUserId(Bytes userId) {
        String username = username(userId);
        return users.find(username).stream()
                .flatMap(user -> user.credentials().stream())
                .filter(credential -> credential.attestationObject() != null)
                .map(credential -> record(username, credential)).toList();
    }

    @Override
    public void delete(Bytes credentialId) {
        throw new UnsupportedOperationException("Passkeys are removed with their user");
    }

    /** A verified registration in the form both platforms can use. */
    Credential credential(CredentialRecord verified) {
        AttestedCredentialData data = attested(verified.getAttestationObject().getBytes());
        return new Credential(verified.getCredentialId().toBase64UrlString(),
                data.getCOSEKey().getPublicKey().getEncoded(), data.getCOSEKey().getAlgorithm().getValue(),
                verified.getSignatureCount(), data.getAaguid().getValue(), "Passkey", Instant.now(),
                verified.getAttestationObject().getBytes());
    }

    private CredentialRecord record(String username, Credential credential) {
        return ImmutableCredentialRecord.builder()
                .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
                .credentialId(Bytes.fromBase64(credential.credentialId()))
                .userEntityUserId(userId(username))
                .publicKey(new ImmutablePublicKeyCose(converter.getCborConverter()
                        .writeValueAsBytes(attested(credential.attestationObject()).getCOSEKey())))
                .signatureCount(credential.counter())
                .transports(Set.of())
                .attestationObject(new Bytes(credential.attestationObject()))
                .created(credential.createdAt())
                .label(credential.label())
                .build();
    }

    private AttestedCredentialData attested(byte[] attestationObject) {
        return converter.getCborConverter().readValue(attestationObject, AttestationObject.class)
                .getAuthenticatorData().getAttestedCredentialData();
    }

    private static Bytes userId(String username) {
        return new Bytes(username.getBytes(StandardCharsets.UTF_8));
    }

    private static String username(Bytes userId) {
        return new String(userId.getBytes(), StandardCharsets.UTF_8);
    }

    static PublicKeyCredentialUserEntity entity(String username, String displayName) {
        return ImmutablePublicKeyCredentialUserEntity.builder()
                .id(userId(username)).name(username).displayName(displayName).build();
    }

    /** The users as Spring Security's WebAuthn sees them; also those about to register. */
    class Users implements PublicKeyCredentialUserEntityRepository {
        @Override
        public PublicKeyCredentialUserEntity findById(Bytes id) {
            return users.find(username(id)).map(user -> entity(user.username(), user.displayName())).orElse(null);
        }

        @Override
        public PublicKeyCredentialUserEntity findByUsername(String username) {
            return entity(username, username);
        }

        @Override
        public void save(PublicKeyCredentialUserEntity userEntity) {
            throw new UnsupportedOperationException("Users are created through Registration");
        }

        @Override
        public void delete(Bytes id) {
            throw new UnsupportedOperationException("Users are removed through UserStore");
        }
    }

    /** For signing in, where a passkey that nobody has is told apart from other failures. */
    static class ForSignIn extends StoredCredentials {

        ForSignIn(UserStore users) {
            super(users);
        }

        @Override
        public CredentialRecord findByCredentialId(Bytes credentialId) {
            CredentialRecord found = super.findByCredentialId(credentialId);
            if (found == null) {
                throw new UnknownPasskeyException();
            }
            return found;
        }
    }
}
