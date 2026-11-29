package com.minecraftcitiesnetwork.tickers.notifications;

import io.github.md5sha256.playernotifications.api.NotificationService;
import io.github.md5sha256.playernotifications.api.NotificationTarget;
import io.github.md5sha256.playernotifications.api.TypedNotification;
import io.github.md5sha256.playernotifications.api.render.RenderableNotification;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.plugin.ServicesManager;
import org.jetbrains.annotations.NotNull;

/**
 * The only class that names player-notifications' types. Nothing here may be touched unless that
 * plugin is enabled.
 */
public final class PnBinding implements NotificationPort {

    private final NotificationService service;
    private final Clock clock;
    private final Executor background;
    private final Logger logger;

    /** @param background runs what blocks on player-notifications' database */
    PnBinding(@NotNull NotificationService service, @NotNull Clock clock, @NotNull Executor background,
              @NotNull Logger logger) {
        this.service = service;
        this.clock = clock;
        this.background = background;
        this.logger = logger;
    }

    /** The notification system as a port; empty when the plugin has not registered its service. */
    public static @NotNull Optional<PnBinding> find(@NotNull ServicesManager services, @NotNull Clock clock,
                                                    @NotNull Executor background, @NotNull Logger logger) {
        return Optional.ofNullable(services.load(NotificationService.class))
                .map(service -> new PnBinding(service, clock, background, logger));
    }

    /**
     * Registers the categories people see in their preferences, and how a stored notice is shown.
     *
     * @param render the notice in today's wording
     */
    public void register(@NotNull Function<TicketNotice, NoticeTexts.Rendered> render) {
        for (NoticeKind kind : NoticeKind.values()) {
            this.service.registerJsonRenderable(kind.key(), TicketNotice.class, (notice, target) -> {
                NoticeTexts.Rendered rendered = render.apply(notice);
                return new RenderableNotification(rendered.title(), rendered.body());
            });
            this.service.dataTypeRegistry().registerDisplayName(kind.key(), kind.label());
            this.service.categoryRegistry().registerCategory(kind.key(), kind.label(), kind.description());
            this.service.categoryRegistry().claimDataType(kind.key(), kind.key());
        }
    }

    /** Undoes {@link #register}, so nothing points at this module once it is unloaded. */
    public void unregister() {
        for (NoticeKind kind : NoticeKind.values()) {
            this.service.categoryRegistry().unclaimDataType(kind.key(), kind.key());
            this.service.dataTypeRegistry().unregisterDisplayName(kind.key());
            this.service.dataTypeRegistry().unregisterPayloadMapping(kind.key());
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> send(@NotNull NoticeKind kind, @NotNull String key,
                                                 @NotNull Optional<Instant> expiry, @NotNull TicketNotice notice,
                                                 @NotNull Set<UUID> recipients) {
        TypedNotification<TicketNotice> notification = new TypedNotification<>(key, this.clock.instant(),
                expiry.orElse(null), new NotificationTarget(List.copyOf(recipients)), kind.key(), notice, 0);
        // Stored, then pushed at once by whatever each recipient chose, even while they are in game.
        return this.service.enqueueAndDeliver(notification, false).exceptionally(thrown -> {
            this.logger.log(Level.WARNING, "Could not send a ticket notification.", thrown);
            return null;
        });
    }

    @Override
    public void clear(@NotNull String key) {
        // clearNotification deletes and commits on the calling thread, and ticket events arrive on the
        // main thread of every server.
        try {
            this.background.execute(() -> {
                try {
                    this.service.clearNotification(key);
                } catch (RuntimeException ex) {
                    this.logger.log(Level.WARNING, "Could not clear a ticket notification.", ex);
                }
            });
        } catch (RejectedExecutionException ex) {
            // The module is stopping. A notification left behind expires or is read.
        }
    }
}
