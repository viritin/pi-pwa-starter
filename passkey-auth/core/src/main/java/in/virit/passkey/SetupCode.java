package in.virit.passkey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Proves that the first administrator has access to the server: the code is only in
 * its log. Without it, whoever finds a new application first would own it. A new one
 * is made at each start, unless the settings fix it.
 */
class SetupCode {

    private static final Logger LOG = LoggerFactory.getLogger(SetupCode.class);

    /** The query parameter of the sign-in page that fills the code in. */
    static final String PARAMETER = "setup";

    /** Without the letters and digits that are easily mistaken for each other. */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    private final String code;
    private final String origin;
    private boolean announced;

    SetupCode(PasskeySettings settings) {
        this.code = settings.setupCode().filter(fixed -> !normalized(fixed).isEmpty()).orElseGet(SetupCode::random);
        this.origin = settings.origin().replaceFirst("/+$", "");
    }

    /** Writes the code to the log, once. */
    synchronized void announce() {
        if (!announced) {
            announced = true;
            LOG.warn("""
                    

                    There is no administrator yet. To register the first one, open
                        {}/login?{}={}
                    or enter the setup code {} on the sign-in page.
                    """, origin, PARAMETER, code, code);
        }
    }

    boolean matches(String given) {
        return given != null && MessageDigest.isEqual(bytes(code), bytes(given));
    }

    private static byte[] bytes(String code) {
        return normalized(code).getBytes(StandardCharsets.UTF_8);
    }

    /** Typed by hand, so case, spaces and dashes do not matter. */
    private static String normalized(String code) {
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static String random() {
        var random = new SecureRandom();
        var code = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                code.append('-');
            }
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
