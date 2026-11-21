package com.minecraftcitiesnetwork.tickers.transcript;

import com.minecraftcitiesnetwork.tickers.api.TranscriptWriter;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.storage.TranscriptStore;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Saves ticket chat and reads it back. The chat itself comes from the chat module; this is only
 * the record, which staff with permission can read for any ticket.
 */
public final class TranscriptService implements TranscriptWriter {

    public static final int PAGE_SIZE = 20;

    private final TranscriptStore store;
    private final AtomicReference<TicketSettings> settings;
    private final Executor dbExecutor;
    private final Logger logger;

    public TranscriptService(@NotNull TranscriptStore store, @NotNull AtomicReference<TicketSettings> settings,
                             @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.store = store;
        this.settings = settings;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
    }

    @Override
    public void write(long ticketId, @NotNull UUID sender, @NotNull String plainText, @NotNull Instant sentTime) {
        CompletableFuture.runAsync(() -> this.store.add(ticketId, sender, plainText, sentTime), this.dbExecutor)
                .exceptionally(thrown -> {
                    this.logger.log(Level.SEVERE, "Could not save a ticket chat message for ticket " + ticketId + ".",
                            unwrap(thrown));
                    return null;
                });
    }

    /** One page of a ticket's chat. A page past the end gives the last page. */
    public @NotNull CompletableFuture<TranscriptPage> page(long ticketId, int page) {
        return CompletableFuture.supplyAsync(() -> {
            int total = this.store.count(ticketId);
            int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
            int shown = Math.clamp(page, 1, pages);
            return new TranscriptPage(ticketId, this.store.page(ticketId, (shown - 1) * PAGE_SIZE, PAGE_SIZE), shown,
                    pages);
        }, this.dbExecutor).whenComplete((result, thrown) -> {
            if (thrown != null) {
                this.logger.log(Level.SEVERE, "Could not read a ticket's transcript.", unwrap(thrown));
            }
        });
    }

    /** The time zone transcript times are shown in. */
    public @NotNull ZoneId zone() {
        return this.settings.get().zone();
    }

    private static @NotNull Throwable unwrap(@NotNull Throwable thrown) {
        return thrown instanceof CompletionException && thrown.getCause() != null ? thrown.getCause() : thrown;
    }
}
