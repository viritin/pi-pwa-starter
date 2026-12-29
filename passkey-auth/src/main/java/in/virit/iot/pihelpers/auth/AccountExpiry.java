package in.virit.iot.pihelpers.auth;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Removes accounts older than {@code starter.auth.account-retention}, counted from
 * their first passkey, so a public demo with open registration does not keep
 * strangers' accounts forever. Does nothing without a retention. Users without a
 * passkey (invited but not yet registered) have no age and are left alone.
 */
@ApplicationScoped
public class AccountExpiry {

    private static final Logger LOG = Logger.getLogger(AccountExpiry.class);

    @Inject
    AuthConfig auth;
    @Inject
    UserStore users;

    private ScheduledExecutorService executor;

    void start(@Observes StartupEvent event) {
        if (auth.accountRetention().isEmpty()) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            var thread = new Thread(runnable, "account-expiry");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(this::removeExpired, 0, 1, TimeUnit.HOURS);
    }

    @PreDestroy
    void stop() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    /** When this user's account is removed, if accounts expire at all. */
    public Optional<Instant> expiresAt(User user) {
        return auth.accountRetention().flatMap(retention -> user.credentials().stream()
                .map(Credential::createdAt)
                .min(Instant::compareTo)
                .map(first -> first.plus(retention)));
    }

    void removeExpired() {
        try {
            Instant now = Instant.now();
            users.all().stream()
                    .filter(user -> expiresAt(user).map(now::isAfter).orElse(false))
                    .filter(user -> !users.isOnlyAdmin(user))
                    .forEach(user -> {
                        LOG.infof("Removing expired account %s", user.username());
                        users.delete(user.username());
                    });
        } catch (RuntimeException e) {
            // Never let the scheduled task die; the next round retries
            LOG.warn("Could not remove expired accounts", e);
        }
    }
}
