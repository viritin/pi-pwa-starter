package in.virit.passkey;

import com.vaadin.flow.component.UI;

import java.util.concurrent.CompletableFuture;

/**
 * Runs the browser half of the WebAuthn ceremony from a Vaadin view: fetches the
 * options, calls {@code navigator.credentials}, sends the answer and reports back
 * whether it succeeded. The same on every platform; only the addresses differ. The
 * passkey prompt only appears in a secure context (HTTPS, or {@code localhost} in
 * development).
 */
final class PasskeyClient {

    private PasskeyClient() {
    }

    /**
     * Binary values travel as base64url. The browsers' own JSON helpers for this are
     * newer than many phones in use, so the conversion is here.
     */
    private static final String HELPERS = """
            const bytes = text => Uint8Array.from(
                    atob(text.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0));
            const text = buffer => {
                let binary = '';
                new Uint8Array(buffer).forEach(b => binary += String.fromCharCode(b));
                return btoa(binary).replace(/\\+/g, '-').replace(/\\//g, '_').replace(/=+$/, '');
            };
            const descriptors = list => (list || []).map(d => ({...d, id: bytes(d.id)}));
            const send = async (path, options) => {
                const response = await fetch(path, options);
                if (!response.ok) {
                    throw Object.assign(new Error(response.status + ' ' + await response.text()),
                            {status: response.status});
                }
                return response;
            };
            const post = (path, credential, response, headers) => send(path, {
                method: 'POST',
                headers: {'Content-Type': 'application/json', ...headers},
                body: JSON.stringify({
                    id: credential.id, rawId: text(credential.rawId), type: credential.type,
                    response, clientExtensionResults: {}
                })
            });
            """;

    /** How signing in went; the names are what the script below returns. */
    enum SignIn {
        OK, FAILED, UNKNOWN_PASSKEY
    }

    /** Discoverable (usernameless) sign-in: the browser offers the passkeys it has for this site. */
    static CompletableFuture<SignIn> login(PasskeyPlatform.Endpoints endpoints) {
        return compute(String.class, HELPERS + """
                try {
                    const options = await (await send($0, {method: $1})).json();
                    options.challenge = bytes(options.challenge);
                    options.allowCredentials = descriptors(options.allowCredentials);
                    const credential = await navigator.credentials.get({publicKey: options});
                    const answer = credential.response;
                    await post($2, credential, {
                        clientDataJSON: text(answer.clientDataJSON),
                        authenticatorData: text(answer.authenticatorData),
                        signature: text(answer.signature),
                        userHandle: answer.userHandle ? text(answer.userHandle) : null
                    });
                    return 'OK';
                } catch (e) {
                    console.warn('passkey sign-in failed', e);
                    return e.status === 404 ? 'UNKNOWN_PASSKEY' : 'FAILED';
                }
                """, endpoints.signInOptions(), endpoints.signInOptionsMethod(), endpoints.signIn())
                .thenApply(SignIn::valueOf);
    }

    /** Creates a passkey and registers it through the endpoints guarded by {@link Registration}. */
    static CompletableFuture<Boolean> register(String optionsPath, String registerPath,
                                               String username, String displayName, String setupCode) {
        return compute(Boolean.class, HELPERS + """
                try {
                    const headers = $4 ? {[$5]: $4} : {};
                    const who = new URLSearchParams({username: $2, displayName: $3 || ''});
                    const options = await (await send($0 + '?' + who, {method: 'GET', headers})).json();
                    options.challenge = bytes(options.challenge);
                    options.user.id = bytes(options.user.id);
                    options.excludeCredentials = descriptors(options.excludeCredentials);
                    const credential = await navigator.credentials.create({publicKey: options});
                    await post($1 + '?' + new URLSearchParams({username: $2}), credential, {
                        clientDataJSON: text(credential.response.clientDataJSON),
                        attestationObject: text(credential.response.attestationObject)
                    }, headers);
                    return true;
                } catch (e) { console.warn('passkey registration failed', e); return false; }
                """, optionsPath, registerPath, username, displayName,
                setupCode, Registration.SETUP_CODE_HEADER);
    }

    /**
     * Runs an {@code async} JS body in the browser and completes with what
     * it returns. The body is wrapped in an async function so it can {@code await};
     * Flow settles the returned promise and marshals the result.
     */
    private static <T> CompletableFuture<T> compute(Class<T> type, String asyncBody, Object... args) {
        CompletableFuture<T> result = new CompletableFuture<>();
        UI.getCurrent().getElement().executeJs("""
                return (async () => {
                %s
                })();
                """.formatted(asyncBody), args)
                .then(type, result::complete,
                        error -> result.completeExceptionally(new RuntimeException(error)));
        return result;
    }
}
