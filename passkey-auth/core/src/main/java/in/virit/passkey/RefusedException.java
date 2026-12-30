package in.virit.passkey;

/**
 * Something is not allowed right now. The message is in English, for logs and
 * endpoints; {@link #getLocalizedMessage()} is for showing to the visitor.
 */
public class RefusedException extends IllegalStateException {

    private final String key;
    private final transient Object[] values;

    /** @param key of the text that tells why, see {@link Texts} */
    RefusedException(String key, Object... values) {
        super(Texts.text(java.util.Locale.ENGLISH, key, values));
        this.key = key;
        this.values = values;
    }

    @Override
    public String getLocalizedMessage() {
        return values == null ? getMessage() : Texts.text(key, values);
    }
}
