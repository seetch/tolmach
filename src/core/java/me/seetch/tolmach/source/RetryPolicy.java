package me.seetch.tolmach.source;

import java.time.Duration;
import java.util.Objects;

/**
 * Bounded exponential backoff retry configuration for network fetches.
 */
public record RetryPolicy(int maxRetries, Duration baseDelay, Duration maxDelay) {

    public static final RetryPolicy DEFAULT = new RetryPolicy(
            2,
            Duration.ofMillis(250),
            Duration.ofSeconds(4)
    );

    public RetryPolicy {
        if (maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must be >= 0");
        }
        Objects.requireNonNull(baseDelay, "baseDelay");
        Objects.requireNonNull(maxDelay, "maxDelay");
        if (baseDelay.isNegative() || maxDelay.isNegative()) {
            throw new IllegalArgumentException("Retry delays must be non-negative");
        }
    }

    /**
     * Computes backoff delay in milliseconds for a zero-based retry attempt index.
     */
    public long delayMillis(int attempt) {
        long base = baseDelay.toMillis();
        if (base <= 0) {
            return 0;
        }
        int shift = Math.min(attempt, 20);
        long exponential = base << shift;
        long cap = maxDelay.toMillis();
        return cap > 0 ? Math.min(exponential, cap) : exponential;
    }
}
