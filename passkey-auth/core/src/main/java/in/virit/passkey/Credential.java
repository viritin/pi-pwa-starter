package in.virit.passkey;

import java.time.Instant;
import java.util.UUID;

/**
 * One registered passkey as plain values, which is what lands on disk; the
 * platform's own types stay out of the files. {@code publicKey} is the X.509
 * encoding, written as Base64. Quarkus signs people in with that, Spring Security
 * with the {@code attestationObject} from the registration. Both platforms store
 * both, so the files move from one to the other. Passkeys stored before that
 * was kept have none, and work only on Quarkus.
 */
public record Credential(
        String credentialId,
        byte[] publicKey,
        long publicKeyAlgorithm,
        long counter,
        UUID aaguid,
        String label,
        Instant createdAt,
        byte[] attestationObject) {

    public Credential withCounter(long newCounter) {
        return new Credential(credentialId, publicKey, publicKeyAlgorithm, newCounter, aaguid, label, createdAt, attestationObject);
    }
}
