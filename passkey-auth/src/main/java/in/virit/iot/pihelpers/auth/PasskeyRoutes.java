package in.virit.iot.pihelpers.auth;

import io.quarkus.arc.Arc;
import io.quarkus.arc.InjectableContext.ContextState;
import io.quarkus.arc.ManagedContext;
import io.quarkus.security.webauthn.WebAuthnAuthenticatorStorage;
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

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Our own registration endpoints, so a passkey can only be enrolled with a valid
 * invitation (or, once, by the first administrator in {@link AuthConfig#bootstrapMode()},
 * or by anyone claiming a free username under {@link AuthConfig#openRegistration()}).
 * The extension's built-in register endpoint stays disabled because it would let
 * anyone register any username. Login needs no such gate, so that one uses the
 * built-in {@code /q/webauthn/login} endpoint.
 * <p>
 * The username is always taken from the server-side invite, never from the
 * request, and — mirroring {@code WebAuthnController} — this code performs the
 * persistence ({@code storage.create}) and sets the login cookie ({@code rememberUser})
 * itself, since {@link WebAuthnSecurity#register} only verifies.
 */
@ApplicationScoped
public class PasskeyRoutes {

    public static final String OPTIONS_PATH = "/passkey/register-options";
    public static final String REGISTER_PATH = "/passkey/register";

    private static final Logger LOG = Logger.getLogger(PasskeyRoutes.class);

    /** What a self-chosen username may be: the same characters the admin forms allow, and not too long. */
    public static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9._-]{1,32}");

    @Inject
    WebAuthnSecurity security;
    @Inject
    WebAuthnAuthenticatorStorage storage;
    @Inject
    UserStore users;
    @Inject
    AuthConfig auth;

    /**
     * The display name asked for with a registration challenge, by username: the
     * bundled webauthn.js sends it only with the challenge request, and the
     * register call that follows carries the username alone. Kept briefly and
     * bounded, as anyone can ask for challenges.
     */
    private final Map<String, PendingName> pendingDisplayNames = new ConcurrentHashMap<>();

    private record PendingName(String displayName, Instant at) {
    }

    public void routes(@Observes Router router) {
        // The invite token travels as a path segment because the bundled webauthn.js
        // always appends its own "?username=..." query string.
        router.get(OPTIONS_PATH).handler(this::registerOptions);
        router.get(OPTIONS_PATH + "/:token").handler(this::registerOptions);
        router.post(REGISTER_PATH).handler(BodyHandler.create()).handler(this::register);
        router.post(REGISTER_PATH + "/:token").handler(BodyHandler.create()).handler(this::register);
    }

    private void registerOptions(RoutingContext ctx) {
        withRequestContext(() ->
                blocking(() -> target(ctx))
                        .invoke(t -> rememberDisplayName(t.username(), ctx.queryParams().get("displayName")))
                        .flatMap(t -> security.getRegisterChallenge(t.username(), t.displayName(), ctx))
                        .map(security::toJsonString))
                .subscribe().with(json -> okJson(ctx, json), err -> fail(ctx, err));
    }

    private void register(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        withRequestContext(() ->
                blocking(() -> target(ctx)).flatMap(t ->
                        security.register(t.username(), body, ctx)
                                .flatMap(record -> blocking(() -> {
                                    if (!t.newAccount()) {
                                        users.ensureUser(t.username(), t.displayName(), t.roles());
                                    } else if (!users.createIfAbsent(t.username(), t.displayName(), t.roles())) {
                                        // Someone claimed the name between the challenge and now
                                        throw new IllegalArgumentException("That username was just taken. Pick another.");
                                    }
                                    return record;
                                }))
                                .call(record -> storage.create(record))
                                .call(record -> blocking(() -> {
                                    if (t.token() != null) {
                                        users.consumeInvite(t.token());
                                    }
                                    return record;
                                }))
                                .replaceWith(t)))
                .subscribe().with(t -> {
                    pendingDisplayNames.remove(t.username());
                    security.rememberUser(t.username(), ctx);
                    ok(ctx);
                }, err -> fail(ctx, err));
    }

    /** Resolves who may register from this request, or throws if it is not allowed. */
    private Target target(RoutingContext ctx) {
        String token = ctx.pathParam("token");
        if (token != null && !token.isBlank()) {
            InviteToken invite = users.findInvite(token).filter(InviteToken::valid)
                    .orElseThrow(() -> new IllegalArgumentException("This registration link is invalid or has expired."));
            // The account as it is now: its roles may have changed since the link was made
            return users.find(invite.username())
                    .map(user -> new Target(user.username(), user.displayName(), user.roles(), token, false))
                    .orElseThrow(() -> new IllegalArgumentException("The account for this registration link no longer exists."));
        }
        if (auth.bootstrapMode()) {
            String username = require(ctx.queryParams().get("username"), "A username is required.");
            String displayName = displayName(ctx, username.trim());
            return new Target(username.trim(),
                    displayName == null || displayName.isBlank() ? username.trim() : displayName.trim(),
                    Set.of(User.ADMIN, User.USER), null, false);
        }
        if (auth.openRegistration()) {
            String username = require(ctx.queryParams().get("username"), "A username is required.").trim();
            String displayName = displayName(ctx, username);
            String problem = openRegistrationProblem(username);
            if (problem != null) {
                throw new IllegalArgumentException(problem);
            }
            // A stranger's display name is shown back to them only; still, keep it short
            String shown = displayName == null || displayName.isBlank() ? username : displayName.trim();
            return new Target(username, shown.length() > 64 ? shown.substring(0, 64) : shown,
                    Set.of(User.USER), null, true);
        }
        throw new IllegalArgumentException("Registration is only possible through an invitation link.");
    }

    /**
     * Why this username cannot be claimed under open registration right now, or
     * null if it can. The sign-up form asks the same before starting the ceremony,
     * so the user sees the reason; here it is enforced.
     */
    public String openRegistrationProblem(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            return "Use 1–32 letters, numbers, dots, dashes or underscores.";
        }
        if (users.find(username).isPresent()) {
            return "That username is taken. Pick another.";
        }
        if (users.count() >= auth.maxUsers()) {
            return "This demo has as many accounts as it can take right now. Try again later.";
        }
        return null;
    }

    /** The display name from this request, or the one given with the user's challenge. */
    private String displayName(RoutingContext ctx, String username) {
        String given = ctx.queryParams().get("displayName");
        if (given != null) {
            return given;
        }
        PendingName pending = pendingDisplayNames.get(username);
        return pending == null ? null : pending.displayName();
    }

    private void rememberDisplayName(String username, String displayName) {
        Instant now = Instant.now();
        pendingDisplayNames.values().removeIf(p -> p.at().isBefore(now.minus(Duration.ofMinutes(10))));
        if (displayName != null && !displayName.isBlank() && pendingDisplayNames.size() < 1000) {
            pendingDisplayNames.put(username, new PendingName(displayName, now));
        }
    }

    private static String require(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    private <T> Uni<T> blocking(Supplier<T> supplier) {
        return Uni.createFrom().item(supplier).runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
    }

    /** Activate a CDI request context around the reactive pipeline, like WebAuthnController does. */
    private <T> Uni<T> withRequestContext(Supplier<Uni<T>> body) {
        ManagedContext requestContext = Arc.container().requestContext();
        requestContext.activate();
        ContextState state = requestContext.getState();
        return body.get().eventually(() -> requestContext.destroy(state));
    }

    private static void okJson(RoutingContext ctx, String json) {
        ctx.response().putHeader(HttpHeaders.CONTENT_TYPE, "application/json").end(json);
    }

    private static void ok(RoutingContext ctx) {
        ctx.response().setStatusCode(204).end();
    }

    private static void fail(RoutingContext ctx, Throwable error) {
        LOG.debugf(error, "Passkey registration rejected");
        String message = error.getMessage() == null ? "Registration failed." : error.getMessage();
        ctx.response().setStatusCode(400).putHeader(HttpHeaders.CONTENT_TYPE, "text/plain").end(message);
    }

    /** {@code newAccount}: the username is claimed by this registration rather than given by an invite. */
    private record Target(String username, String displayName, Set<String> roles, String token, boolean newAccount) {
    }
}
