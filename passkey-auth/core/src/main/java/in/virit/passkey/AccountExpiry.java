package in.virit.passkey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Removes accounts older than {@code passkey.account-retention}, counted from
 * their first passkey, so a public demo with open registration does not keep
 * strangers' accounts forever. Does nothing without a retention. Users without a
 * passkey (invited but not yet registered) have no age and are left alone.
 */
public class AccountExpiry implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(AccountExpiry.class);

    private final AuthConfig auth;
    private final UserStore users;

    private ScheduledExecutorService executor;

    public AccountExpiry(AuthConfig auth, UserStore users) {
        this.auth = auth;
        this.users = users;
    }

    /** Starts the hourly check; called by the platform once the application is up. */
    public void start() {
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

    @Override
    public void close() {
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
                        LOG.info("Removing expired account {}", user.username());
                        users.delete(user.username());
                    });
        } catch (RuntimeException e) {
            // Never let the scheduled task die; the next round retries
            LOG.warn("Could not remove expired accounts", e);
        }
    }
}
