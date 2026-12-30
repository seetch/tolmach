package me.seetch.tolmach.source;

import me.seetch.tolmach.api.LoadResult;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Internal HTTP helper with User-Agent, bounded retries, backoff, and SHA-1 verification.
 */
public final class HttpTransport {

    public static final String USER_AGENT = "Tolmach/2.0.0 (+https://github.com/seetch/tolmach)";

    private final HttpClient httpClient;
    private final Duration requestTimeout;
    private final RetryPolicy retryPolicy;

    public HttpTransport(HttpClient httpClient, Duration requestTimeout, RetryPolicy retryPolicy) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout");
        this.retryPolicy = Objects.requireNonNull(retryPolicy, "retryPolicy");
    }

    public HttpResult getBytes(URI uri, String expectedSha1) throws InterruptedException {
        Objects.requireNonNull(uri, "uri");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, */*;q=0.1")
                .GET()
                .build();

        int maxAttempts = retryPolicy.maxRetries() + 1;
        HttpResult lastFailure = null;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Interrupted before HTTP request to " + uri);
            }
            try {
                HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (status == 200) {
                    byte[] body = response.body();
                    if (expectedSha1 != null && !expectedSha1.isEmpty()) {
                        String actualSha1 = sha1Hex(body);
                        if (!expectedSha1.equalsIgnoreCase(actualSha1)) {
                            lastFailure = new HttpResult.Failure(
                                    LoadResult.FailureReason.CHECKSUM_MISMATCH,
                                    "SHA-1 mismatch for " + uri + ": expected " + expectedSha1 + ", got " + actualSha1,
                                    null
                            );
                            if (attempt + 1 < maxAttempts) {
                                sleepBackoff(attempt);
                                continue;
                            }
                            return lastFailure;
                        }
                    }
                    return new HttpResult.Ok(body);
                }
                if (status == 404) {
                    return new HttpResult.NotFound("HTTP 404 for " + uri);
                }
                boolean retryable = status == 408 || status == 429 || status >= 500;
                lastFailure = new HttpResult.Failure(
                        LoadResult.FailureReason.IO_ERROR,
                        "HTTP " + status + " for " + uri,
                        null
                );
                if (!retryable || attempt + 1 >= maxAttempts) {
                    return lastFailure;
                }
            } catch (IOException e) {
                lastFailure = new HttpResult.Failure(
                        LoadResult.FailureReason.IO_ERROR,
                        "I/O error fetching " + uri + ": " + e.getMessage(),
                        e
                );
                if (attempt + 1 >= maxAttempts) {
                    return lastFailure;
                }
            }
            sleepBackoff(attempt);
        }
        return lastFailure != null
                ? lastFailure
                : new HttpResult.Failure(LoadResult.FailureReason.IO_ERROR, "Failed to fetch " + uri, null);
    }

    private void sleepBackoff(int attempt) throws InterruptedException {
        long delayMs = retryPolicy.delayMillis(attempt);
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
    }

    public static String sha1Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 MessageDigest unavailable", e);
        }
    }

    public sealed interface HttpResult permits HttpResult.Ok, HttpResult.NotFound, HttpResult.Failure {
        record Ok(byte[] body) implements HttpResult {}
        record NotFound(String detail) implements HttpResult {}
        record Failure(LoadResult.FailureReason reason, String detail, Throwable cause) implements HttpResult {}
    }
}
