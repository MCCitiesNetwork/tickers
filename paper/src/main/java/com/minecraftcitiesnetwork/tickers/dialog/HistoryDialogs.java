package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.command.StatsReplies;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.stats.HistoryEntry;
import com.minecraftcitiesnetwork.tickers.stats.StatsService;
import com.minecraftcitiesnetwork.tickers.ticket.TicketDetails;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptLine;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptService;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The history of finished tickets as a dialog: a page of tickets, and one ticket's details.
 * Server-only; what each line says is decided by the tested replies.
 */
public final class HistoryDialogs {

    private final DialogRenderer renderer;
    private final StatsService stats;
    private final TicketDetails details;
    private final NameResolver names;
    private final StatsReplies statsReplies;
    private final TicketReplies ticketReplies;
    private final TranscriptService transcripts;
    private final Executor mainThread;
    private final Logger logger;

    public HistoryDialogs(@NotNull DialogRenderer renderer, @NotNull StatsService stats, @NotNull TicketDetails details,
                          @NotNull NameResolver names, @NotNull StatsReplies statsReplies,
                          @NotNull TicketReplies ticketReplies, @NotNull TranscriptService transcripts,
                          @NotNull Executor mainThread,
            @NotNull Logger logger) {
        this.logger = logger;
        this.renderer = renderer;
        this.stats = stats;
        this.details = details;
        this.names = names;
        this.statsReplies = statsReplies;
        this.ticketReplies = ticketReplies;
        this.transcripts = transcripts;
        this.mainThread = mainThread;
    }

    public void open(@NotNull Player staff, int page) {
        this.stats.history(page).thenCompose(history -> {
            Set<UUID> involved = new HashSet<>();
            for (HistoryEntry entry : history.entries()) {
                involved.add(entry.ticket().owner());
                entry.finishedBy().ifPresent(involved::add);
            }
            return this.names.namesOf(involved).thenApply(resolved -> {
                List<Component> lines = this.statsReplies.history(history, resolved);
                List<QueueRow> rows = new ArrayList<>();
                // The first line is the header, or the "nothing yet" message when the page is empty.
                for (int index = 0; index < history.entries().size(); index++) {
                    HistoryEntry entry = history.entries().get(index);
                    rows.add(new QueueRow(entry.ticket().id(), lines.get(index + 1),
                            Component.text(entry.rejectReason().orElse(entry.ticket().description())), false));
                }
                return new QueuePageModel(lines.getFirst(), Component.empty(), rows,
                        history.page() > 1 ? Optional.of(history.page() - 1) : Optional.empty(),
                        history.page() < history.pages() ? Optional.of(history.page() + 1) : Optional.empty());
            });
        }).thenAcceptAsync(model -> {
            if (staff.isOnline()) {
                staff.showDialog(this.renderer.queuePage(model, (viewer, ticketId) -> openTicket(viewer, ticketId, page),
                        this::open));
            }
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    private void openTicket(@NotNull Player staff, long ticketId, int page) {
        this.stats.entry(ticketId).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.<Runnable>completedFuture(() -> open(staff, page));
            }
            HistoryEntry entry = found.get();
            return this.details.of(entry.ticket()).thenCompose(typeData -> {
                Set<UUID> involved = new HashSet<>(entry.handlers());
                involved.add(entry.ticket().owner());
                entry.finishedBy().ifPresent(involved::add);
                Optional.ofNullable(typeData.get(ReportType.REPORTED_FIELD)).map(UUID::fromString).ifPresent(involved::add);
                return this.names.namesOf(involved).thenApply(resolved -> (Runnable) () -> {
                    List<Component> lines = new ArrayList<>(this.ticketReplies.info(entry.ticket(), resolved, typeData));
                    lines.addAll(this.statsReplies.ending(entry, resolved));
                    if (staff.hasPermission(Permissions.TRANSCRIPT)) {
                        staff.showDialog(this.renderer.detailWithButton(lines.getFirst(),
                                lines.subList(1, lines.size()), this.ticketReplies.message(MessageKeys.TRANSCRIPT_BUTTON),
                                viewer -> openTranscript(viewer, ticketId, 1, back -> openTicket(back, ticketId, page)),
                                viewer -> open(viewer, page)));
                    } else {
                        staff.showDialog(this.renderer.ticketDetail(lines.getFirst(), lines.subList(1, lines.size()),
                                null, null, viewer -> open(viewer, page)));
                    }
                });
            });
        }).thenAcceptAsync(show -> {
            if (staff.isOnline()) {
                show.run();
            }
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    /**
     * Shows one page of a ticket's saved chat.
     *
     * @param onBack where the Back button goes
     */
    public void openTranscript(@NotNull Player staff, long ticketId, int page, @NotNull Consumer<Player> onBack) {
        this.transcripts.page(ticketId, page).thenCompose(transcript -> this.names
                .namesOf(transcript.lines().stream().map(TranscriptLine::sender).toList())
                .thenApply(resolved -> this.ticketReplies.transcript(transcript, resolved)))
                .thenAcceptAsync(lines -> {
                    if (staff.isOnline()) {
                        staff.showDialog(this.renderer.ticketDetail(lines.getFirst(), lines.subList(1, lines.size()),
                                null, null, onBack));
                    }
                }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    /** Asks before resetting a staff member's stats, then resets them. */
    public void confirmReset(@NotNull Player admin, @NotNull UUID target, @NotNull String targetName) {
        ConfirmModel model = new ConfirmModel(this.statsReplies.message(MessageKeys.RESET_CONFIRM_TITLE),
                this.statsReplies.message(MessageKeys.RESET_CONFIRM_BODY, MessageContainer.value("staff", targetName)),
                this.statsReplies.message(MessageKeys.RESET_CONFIRM), this.statsReplies.message(MessageKeys.SHOP_CANCEL));
        admin.showDialog(this.renderer.confirm(model, confirmer -> this.stats
                .reset(target, Optional.of(confirmer.getUniqueId()))
                .thenAcceptAsync(done -> {
                    if (confirmer.isOnline()) {
                        confirmer.sendMessage(this.statsReplies.resetDone(targetName));
                    }
                }, this.mainThread)
                .exceptionally(thrown -> failed(confirmer, thrown))));
    }

    private Void failed(@NotNull Player staff, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(this.logger, "finish what a player asked for in a dialog", thrown);
        this.mainThread.execute(() -> {
            if (staff.isOnline()) {
                staff.sendMessage(this.statsReplies.message(MessageKeys.COMMON_ERROR));
            }
        });
        return null;
    }
}
