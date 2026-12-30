package in.virit.passkey.quarkus;

import in.virit.passkey.Credential;
import in.virit.passkey.RefusedException;
import in.virit.passkey.Registration;
import in.virit.passkey.UnknownPasskeyException;
import in.virit.passkey.UserStore;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InjectableContext.ContextState;
import io.quarkus.arc.ManagedContext;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord;
import io.quarkus.security.webauthn.WebAuthnSecurity;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Base64;
import java.util.function.Supplier;

/**
 * The endpoints for registering, open only to those {@link Registration} lets in,
 * and for signing in. The extension's built-in ones stay disabled: its registration
 * would let anyone register any username, and its sign-in takes a passkey it does
 * not know for an internal error.
 */
@ApplicationScoped
public class PasskeyRoutes {

    static final String SIGN_IN_PATH = "/passkey/sign-in";

    private static final Logger LOG = Logger.getLogger(PasskeyRoutes.class);

    @Inject
    WebAuthnSecurity security;
    @Inject
    Registration registration;
    @Inject
    UserStore users;

    void routes(@Observes Router router) {
        router.post(SIGN_IN_PATH).handler(BodyHandler.create()).handler(this::signIn);
        router.get(Registration.OPTIONS_PATH).handler(this::options);
        router.get(Registration.OPTIONS_PATH + "/:token").handler(this::options);
        router.post(Registration.REGISTER_PATH).handler(BodyHandler.create()).handler(this::register);
        router.post(Registration.REGISTER_PATH + "/:token").handler(BodyHandler.create()).handler(this::register);
    }

    private void options(RoutingContext ctx) {
        withRequestContext(() -> blocking(() -> registration.begin(request(ctx)))
                .flatMap(account -> security.getRegisterChallenge(account.username(), account.displayName(), ctx))
                .map(security::toJsonString))
                .subscribe().with(
                        json -> ctx.response().putHeader(HttpHeaders.CONTENT_TYPE, "application/json").end(json),
                        error -> refuse(ctx, error));
    }

    private void register(RoutingContext ctx) {
        withRequestContext(() -> blocking(() -> registration.begin(request(ctx)))
                .flatMap(account -> security.register(account.username(), ctx.body().asJsonObject(), ctx))
                .flatMap(verified -> blocking(() -> registration.complete(request(ctx),
                        credential(verified, ctx.body().asJsonObject())))))
                .subscribe().with(
                        user -> {
                            security.rememberUser(user.username(), ctx);
                            ctx.response().setStatusCode(204).end();
                        },
                        error -> refuse(ctx, error));
    }

    private void signIn(RoutingContext ctx) {
        withRequestContext(() -> security.login(ctx.body().asJsonObject(), ctx)
                .call(verified -> blocking(() -> {
                    users.updateCounter(verified.getCredentialID(), verified.getCounter());
                    return verified;
                })))
                .subscribe().with(
                        verified -> {
                            security.rememberUser(verified.getUsername(), ctx);
                            ctx.response().setStatusCode(204).end();
                        },
                        error -> refuseSignIn(ctx, error));
    }

    private static Registration.Request request(RoutingContext ctx) {
        return new Registration.Request(ctx.pathParam("token"),
                ctx.queryParams().get("username"), ctx.queryParams().get("displayName"),
                ctx.request().getHeader(Registration.SETUP_CODE_HEADER));
    }

    private static Credential credential(WebAuthnCredentialRecord verified, JsonObject body) {
        var data = verified.getRequiredPersistedData();
        return new Credential(data.credentialId(), data.publicKey(), data.publicKeyAlgorithm(), data.counter(),
                data.aaguid(), "Passkey", Instant.now(),
                Base64.getUrlDecoder().decode(body.getJsonObject("response").getString("attestationObject")));
    }

    private static <T> Uni<T> blocking(Supplier<T> supplier) {
        return Uni.createFrom().item(supplier).runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
    }

    /** Activates a CDI request context around the reactive pipeline, like the extension's own endpoints do. */
    private static <T> Uni<T> withRequestContext(Supplier<Uni<T>> body) {
        ManagedContext requestContext = Arc.container().requestContext();
        requestContext.activate();
        ContextState state = requestContext.getState();
        return body.get().eventually(() -> requestContext.destroy(state));
    }

    private static void refuseSignIn(RoutingContext ctx, Throwable error) {
        if (error instanceof UnknownPasskeyException) {
            LOG.info("Sign-in refused: " + error.getMessage());
            end(ctx, 404, error.getMessage());
        } else {
            LOG.warn("Sign-in refused: " + error);
            LOG.debug("Sign-in refused", error);
            end(ctx, 401, "Signing in failed.");
        }
    }

    /** Only our own reasons are told; what went wrong with a credential goes to the log. */
    private static void refuse(RoutingContext ctx, Throwable error) {
        LOG.debug("Passkey registration refused", error);
        end(ctx, 400, error instanceof RefusedException ? error.getMessage() : "Registration failed.");
    }

    private static void end(RoutingContext ctx, int status, String message) {
        ctx.response().setStatusCode(status).putHeader(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8").end(message);
    }
}
