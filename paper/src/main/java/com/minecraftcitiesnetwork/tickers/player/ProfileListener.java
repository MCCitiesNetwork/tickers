package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the network's picture of a player current as they come and go: their profile, their
 * presence, the effects they should have, and the waiting-tickets notice for staff.
 */
public final class ProfileListener implements Listener {

    private final Consumer<Profile> recordProfile;
    private final PresenceWriter presenceWriter;
    private final Supplier<CompletableFuture<Integer>> waitingCount;
    private final Function<UUID, CompletableFuture<Optional<Ticket>>> leading;
    private final StaffEffects effects;
    private final MessageContainer messages;
    private final AtomicReference<TicketSettings> settings;
    private final String serverId;
    private final Clock clock;
    private final LoggedTasks tasks;
    private final Executor mainThread;
    private final Predicate<UUID> onDuty;
    private final AtomicReference<TierSettings> tiers;

    /**
     * @param recordProfile blocking: stores the profile
     * @param waitingCount  how many tickets are waiting
     * @param leading       the ticket a staff member is leading right now
     * @param onDuty        whether a staff member is taking tickets
     */
    public ProfileListener(@NotNull Consumer<Profile> recordProfile, @NotNull PresenceWriter presenceWriter,
                           @NotNull Supplier<CompletableFuture<Integer>> waitingCount,
                           @NotNull Function<UUID, CompletableFuture<Optional<Ticket>>> leading,
                           @NotNull StaffEffects effects, @NotNull MessageContainer messages,
                           @NotNull AtomicReference<TicketSettings> settings, @NotNull String serverId,
                           @NotNull Clock clock, @NotNull Executor ioExecutor, @NotNull Executor mainThread,
                           @NotNull Predicate<UUID> onDuty, @NotNull AtomicReference<TierSettings> tiers,
                           @NotNull Logger logger) {
        this.recordProfile = recordProfile;
        this.presenceWriter = presenceWriter;
        this.waitingCount = waitingCount;
        this.leading = leading;
        this.effects = effects;
        this.messages = messages;
        this.settings = settings;
        this.serverId = serverId;
        this.clock = clock;
        this.tasks = new LoggedTasks(ioExecutor, logger);
        this.mainThread = mainThread;
        this.onDuty = onDuty;
        this.tiers = tiers;
    }

    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        boolean staff = player.hasPermission(Permissions.STAFF);
        Optional<String> tier = staff
                ? TierResolver.tierOf(this.tiers.get(), player::hasPermission).map(Tier::id) : Optional.empty();
        joined(player.getUniqueId(), player.getName(), staff, tier, new BukkitPlayerState(player));
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        left(event.getPlayer().getUniqueId(), new BukkitPlayerState(event.getPlayer()));
    }

    // Plain values in, so a test needs no event and no Player.
    void joined(@NotNull UUID player, @NotNull String name, boolean staff, @NotNull Optional<String> tier,
                @NotNull PlayerState state) {
        Profile profile = new Profile(player, name, this.serverId,
                this.clock.instant().truncatedTo(ChronoUnit.SECONDS), staff, tier);
        // Players who are not staff always count as on duty: the flag only means something for staff.
        PresenceEntry entry = new PresenceEntry(this.serverId, staff, tier, !staff || this.onDuty.test(player));
        // Its own task: a profile that cannot be stored must not cost the player their presence.
        this.tasks.run("store a player's profile", () -> this.recordProfile.accept(profile));
        this.presenceWriter.joined(player, entry);
        if (!staff) {
            return;
        }
        // A staff member who changed server, or whose server restarted, mid-ticket.
        // A failed lookup is logged by the service that made it; what is done with the answer is logged here.
        this.leading.apply(player).thenAcceptAsync(ticket -> this.tasks.guard(
                "restore a staff member's effects when they joined",
                // Does nothing if they left while it was being looked up.
                () -> this.effects.joined(state, ticket.isPresent())), this.mainThread);
        if (this.settings.get().joinNotice()) {
            this.waitingCount.get().thenAcceptAsync(count -> this.tasks.guard(
                    "tell a staff member what is waiting when they joined", () -> {
                if (state.isConnected()) {
                    state.send(joinNotice(count));
                }
            }), this.mainThread);
        }
    }

    void left(@NotNull UUID player, @NotNull PlayerState state) {
        // Before the game saves them: see StaffEffects.leaving.
        this.effects.leaving(state);
        this.presenceWriter.left(player);
    }

    private @NotNull Component joinNotice(int count) {
        if (count == 0) {
            return this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_NONE);
        }
        if (count == 1) {
            return this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_ONE);
        }
        return this.messages.messageFor(MessageKeys.ALERT_JOIN_NOTICE_MANY,
                MessageContainer.value("count", String.valueOf(count)));
    }
}
