package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.collab.CollaborationService;
import com.minecraftcitiesnetwork.tickers.collab.EscalateResult;
import com.minecraftcitiesnetwork.tickers.collab.EscalationCandidate;
import com.minecraftcitiesnetwork.tickers.collab.EscalationOptions;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.player.EventEffects;
import com.minecraftcitiesnetwork.tickers.player.TierResolver;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Escalating a ticket: the dialog listing who is free to take it, and the handover. Server-only;
 * the rules are in {@link CollaborationService} and {@link EscalateBuilder}.
 */
public final class CollabDialogs {

    private final DialogRenderer renderer;
    private final EscalateBuilder builder;
    private final CollaborationService collab;
    private final NameResolver names;
    private final TicketReplies replies;
    private final EventEffects effects;
    private final AtomicReference<TierSettings> tiers;
    private final Executor mainThread;
    private final Logger logger;

    public CollabDialogs(@NotNull DialogRenderer renderer, @NotNull EscalateBuilder builder,
                         @NotNull CollaborationService collab, @NotNull NameResolver names,
                         @NotNull TicketReplies replies, @NotNull EventEffects effects,
                         @NotNull AtomicReference<TierSettings> tiers, @NotNull Executor mainThread,
            @NotNull Logger logger) {
        this.logger = logger;
        this.renderer = renderer;
        this.builder = builder;
        this.collab = collab;
        this.names = names;
        this.replies = replies;
        this.effects = effects;
        this.tiers = tiers;
        this.mainThread = mainThread;
    }

    /** Shows who the lead can escalate to, or tells them why they cannot. */
    public void openEscalate(@NotNull Player lead) {
        this.collab.escalationOptions(lead.getUniqueId(), lead.getName(), tierOf(lead)).thenCompose(options -> {
            Set<UUID> involved = new HashSet<>();
            if (options instanceof EscalationOptions.Available available) {
                involved.add(available.ticket().owner());
                available.candidates().stream().map(EscalationCandidate::staff).forEach(involved::add);
            }
            return this.names.namesOf(involved).thenApply(resolved -> (Runnable) () -> {
                if (options instanceof EscalationOptions.Available available && !available.candidates().isEmpty()) {
                    lead.showDialog(this.renderer.escalate(this.builder.build(available,
                            this.replies.tierLabel(available.tier()), resolved), this::escalate));
                } else {
                    lead.sendMessage(this.replies.escalationNotice(options));
                }
            });
        }).thenAcceptAsync(show -> {
            if (lead.isOnline()) {
                show.run();
            }
        }, this.mainThread).exceptionally(thrown -> failed(lead, thrown));
    }

    private void escalate(@NotNull Player lead, @NotNull UUID to) {
        this.collab.escalate(lead.getUniqueId(), lead.getName(), tierOf(lead), to).thenCompose(result -> {
            Set<UUID> involved = new HashSet<>(List.of(to));
            if (result instanceof EscalateResult.Escalated escalated) {
                involved.add(escalated.ticket().owner());
            }
            return this.names.namesOf(involved).thenApply(resolved -> (Runnable) () -> {
                lead.sendMessage(this.replies.escalated(result, Names.display(to, resolved), resolved));
                if (result instanceof EscalateResult.Escalated) {
                    this.effects.ended(lead.getUniqueId());
                }
            });
        }).thenAcceptAsync(reply -> {
            if (lead.isOnline()) {
                reply.run();
            }
        }, this.mainThread).exceptionally(thrown -> failed(lead, thrown));
    }

    private @NotNull Optional<String> tierOf(@NotNull Player staff) {
        return TierResolver.tierOf(this.tiers.get(), staff::hasPermission).map(Tier::id);
    }

    /** A service has logged its own failure; anything else is logged here. The player only learns that something failed. */
    private Void failed(@NotNull Player player, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(this.logger, "finish what a player asked for in a dialog", thrown);
        this.mainThread.execute(() -> {
            if (player.isOnline()) {
                player.sendMessage(this.replies.message(MessageKeys.COMMON_ERROR));
            }
        });
        return null;
    }
}
