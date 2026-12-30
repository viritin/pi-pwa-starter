package in.virit.passkey;

/**
 * What this library needs from the framework it runs on. The framework's own
 * security does the cryptography, keeps the challenges and remembers who is signed
 * in; here it tells where to reach it and who the visitor is.
 */
public interface PasskeyPlatform {

    /** Who is behind the request being handled. */
    Visitor visitor();

    /** The framework's own addresses. */
    Endpoints endpoints();

    sealed interface Visitor {
        record SignedIn(String username) implements Visitor {
        }

        record Anonymous() implements Visitor {
        }

        /** There is no request to tell by, such as over a websocket on Quarkus. */
        record Unknown() implements Visitor {
        }
    }

    /**
     * Where the browser signs in and out.
     *
     * @param signIn              answers 404 to a passkey nobody here has, see {@link UnknownPasskeyException}
     * @param signInOptionsMethod {@code GET} or {@code POST}
     * @param signOut             opened as a page; ends the sign-in and goes to the front page
     */
    record Endpoints(String signInOptions, String signInOptionsMethod, String signIn, String signOut) {
    }
}
