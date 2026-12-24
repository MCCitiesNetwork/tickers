package com.minecraftcitiesnetwork.tickers.notifications;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/** What the module asks of the notification system, with none of its types, so the rules test without it. */
public interface NotificationPort {

    /**
     * Stores a notification and pushes it straight away, by whatever each recipient has chosen.
     *
     * @param key    identifies it, so it can be removed later
     * @param expiry when it stops mattering; empty to keep it until read
     * @return done once it is stored, or could not be: it never fails, the port logs that itself
     */
    @NotNull CompletableFuture<Void> send(@NotNull NoticeKind kind, @NotNull String key,
                                          @NotNull Optional<Instant> expiry, @NotNull TicketNotice notice,
                                          @NotNull Set<UUID> recipients);

    /**
     * Puts a notification in the recipients' inboxes as already read, in the background, without
     * pushing it: for people the ticket system has just told itself.
     */
    void keep(@NotNull NoticeKind kind, @NotNull String key, @NotNull TicketNotice notice,
              @NotNull Set<UUID> recipients);

    /** Removes a notification from every inbox on this server, in the background. */
    void clear(@NotNull String key);
}
