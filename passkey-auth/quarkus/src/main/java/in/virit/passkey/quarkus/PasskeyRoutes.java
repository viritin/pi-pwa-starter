package in.virit.passkey.quarkus;

import in.virit.passkey.Credential;
import in.virit.passkey.RefusedException;
import in.virit.passkey.Registration;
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
 * The registration endpoints, open only to those {@link Registration} lets in. The
 * extension's built-in register endpoint stays disabled because it would let anyone
 * register any username. Signing in needs no such gate, so that one uses the
 * built-in {@code /q/webauthn/login} endpoint.
 */
@ApplicationScoped
public class PasskeyRoutes {

    private static final Logger LOG = Logger.getLogger(PasskeyRoutes.class);

    @Inject
    WebAuthnSecurity security;
    @Inject
    Registration registration;

    void routes(@Observes Router router) {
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

    /** Only our own reasons are told; what went wrong with a credential goes to the log. */
    private static void refuse(RoutingContext ctx, Throwable error) {
        LOG.debug("Passkey registration refused", error);
        ctx.response().setStatusCode(400).putHeader(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8")
                .end(error instanceof RefusedException ? error.getMessage() : "Registration failed.");
    }
}
