package in.virit.passkey;

/**
 * Someone tried to sign in with a passkey that no account here has. The browser
 * offers every passkey made for the same host name, so it may belong to another
 * application, as is usual on localhost, or to an account that has been removed.
 * The sign-in endpoints answer it with 404, for the page to say so.
 */
public class UnknownPasskeyException extends RefusedException {

    public UnknownPasskeyException() {
        super("sign-in.unknown");
    }
}
