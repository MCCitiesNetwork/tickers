package com.minecraftcitiesnetwork.tickers.webhooks;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Posts JSON to a webhook, off the main thread. When Discord says to slow down, it waits as long
 * as it is told and tries again. A server error or a network failure is retried a few times,
 * then the post is dropped with a warning: a ticket event must never wait on Discord.
 */
public final class WebhookSender {

    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR = 500;
    private static final int MAX_RETRIES = 3;
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final double MAX_WAIT_SECONDS = 60;
    private static final double MILLIS_PER_SECOND = 1000;

    private final HttpClient client;
    private final ScheduledExecutorService executor;
    private final long firstRetryMillis;
    private final Logger logger;
    /** The posts neither accepted nor given up on yet. */
    private final Set<CompletableFuture<Boolean>> unfinished = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    /**
     * @param executor         runs the requests and their retries; the caller shuts it down, then calls {@link #close}
     * @param firstRetryMillis the wait before the first retry of a failure; it doubles each time
     */
    public WebhookSender(@NotNull ScheduledExecutorService executor, long firstRetryMillis, @NotNull Logger logger) {
        this.executor = executor;
        this.firstRetryMillis = firstRetryMillis;
        this.logger = logger;
        this.client = HttpClient.newBuilder().executor(executor).connectTimeout(TIMEOUT).build();
    }

    /** @return completes with whether the post was accepted, once it is or has been given up on */
    public @NotNull CompletableFuture<Boolean> send(@NotNull String webhookName, @NotNull URI url,
                                                    @NotNull String json) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        this.unfinished.add(done);
        done.whenComplete((posted, thrown) -> this.unfinished.remove(done));
        if (this.closed) {
            done.complete(false);
        } else {
            attempt(webhookName, url, json, 0, done);
        }
        return done;
    }

    /**
     * Gives up on every post not finished yet and closes the connection to Discord, for when the
     * module stops. A retry that was waiting for its turn, or a request cut off with the pool, would
     * otherwise never say how it ended. Nothing is logged about a post after this.
     */
    public void close() {
        this.closed = true;
        // A post added while this runs sees closed, or is in the set by now: either way it ends.
        List.copyOf(this.unfinished).forEach(done -> done.complete(false));
        // The client is this sender's own. Its requests still on their way are cut off.
        this.client.shutdownNow();
    }

    private void attempt(@NotNull String name, @NotNull URI url, @NotNull String json, int retries,
                         @NotNull CompletableFuture<Boolean> done) {
        HttpRequest request = HttpRequest.newBuilder(url).timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
        this.client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, thrown) -> {
            if (this.closed) {
                // Already given up on by close: a request cut off by the module stopping is not reported.
                done.complete(false);
                return;
            }
            if (thrown == null && response.statusCode() < 300) {
                done.complete(true);
                return;
            }
            boolean limited = thrown == null && response.statusCode() == TOO_MANY_REQUESTS;
            boolean retryable = limited || thrown != null || response.statusCode() >= SERVER_ERROR;
            String problem = thrown != null ? thrown.toString() : "HTTP " + response.statusCode();
            if (!retryable || retries >= MAX_RETRIES) {
                // The address holds a secret token, so only the webhook's name is logged.
                this.logger.warning("Could not post to the webhook \"" + name + "\" (" + problem
                        + "); this event was not posted.");
                done.complete(false);
                return;
            }
            long waitMillis = limited ? retryAfterMillis(response.body()) : this.firstRetryMillis << retries;
            retryLater(name, url, json, retries + 1, done, waitMillis);
        });
    }

    /**
     * Whatever goes wrong here would otherwise end up in a future nobody looks at, and the post
     * would neither succeed nor be reported as given up.
     */
    private void retryLater(@NotNull String name, @NotNull URI url, @NotNull String json, int retries,
                            @NotNull CompletableFuture<Boolean> done, long waitMillis) {
        try {
            this.executor.schedule(() -> {
                try {
                    attempt(name, url, json, retries, done);
                } catch (RuntimeException ex) {
                    this.logger.log(Level.WARNING, "Could not post to the webhook \"" + name
                            + "\"; this event was not posted.", ex);
                    done.complete(false);
                }
            }, waitMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ex) {
            // The module is stopping, and drops what it had not posted yet.
            done.complete(false);
        }
    }

    /** How long Discord asked us to wait: {@code retry_after}, in seconds, in the reply's JSON. */
    private static long retryAfterMillis(@NotNull String body) {
        double seconds = 1;
        try {
            JsonElement retryAfter = JsonParser.parseString(body).getAsJsonObject().get("retry_after");
            if (retryAfter != null) {
                seconds = retryAfter.getAsDouble();
            }
        } catch (RuntimeException ex) {
            // Not the JSON we expected: wait the default second.
        }
        return (long) (Math.clamp(seconds, 0, MAX_WAIT_SECONDS) * MILLIS_PER_SECOND);
    }
}
