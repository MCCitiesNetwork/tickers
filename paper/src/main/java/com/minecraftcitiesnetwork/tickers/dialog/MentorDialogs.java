package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.collab.MentorService;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The dialog for setting up who mentors whom. Server-only; the rules are in {@link MentorService},
 * {@link MentorBuilder} and {@link MentorInput}.
 */
public final class MentorDialogs {

    private final DialogRenderer renderer;
    private final MentorBuilder builder;
    private final MentorService mentors;
    private final NameResolver names;
    private final TicketReplies replies;
    private final Executor mainThread;
    private final Logger logger;

    public MentorDialogs(@NotNull DialogRenderer renderer, @NotNull MentorBuilder builder,
                         @NotNull MentorService mentors, @NotNull NameResolver names,
                         @NotNull TicketReplies replies, @NotNull Executor mainThread,
            @NotNull Logger logger) {
        this.logger = logger;
        this.renderer = renderer;
        this.builder = builder;
        this.mentors = mentors;
        this.names = names;
        this.replies = replies;
        this.mainThread = mainThread;
    }

    public void open(@NotNull Player manager) {
        this.mentors.list()
                .thenCompose(all -> this.names.namesOf(all.stream()
                                .flatMap(entry -> Stream.of(entry.mentor(), entry.mentee())).toList())
                        .thenApply(resolved -> this.builder.build(all, resolved)))
                .thenAcceptAsync(model -> {
                    if (manager.isOnline()) {
                        manager.showDialog(this.renderer.mentors(model, this::add, this::remove));
                    }
                }, this.mainThread).exceptionally(thrown -> failed(manager, thrown));
    }

    private void add(@NotNull Player manager, @NotNull String typedMentor, @NotNull String typedMentee) {
        Optional<MentorInput> input = MentorInput.parse(typedMentor, typedMentee);
        if (input.isEmpty()) {
            manager.sendMessage(this.replies.message(MessageKeys.MENTOR_DIALOG_MISSING));
            open(manager);
            return;
        }
        String mentorName = input.get().mentor();
        String menteeName = input.get().mentee();
        this.names.uuidOf(mentorName).thenCompose(mentor -> this.names.uuidOf(menteeName).thenCompose(mentee -> {
            if (mentor.isEmpty() || mentee.isEmpty()) {
                return done(this.replies.message(MessageKeys.COMMON_UNKNOWN_PLAYER,
                        MessageContainer.value("name", mentor.isEmpty() ? mentorName : menteeName)));
            }
            if (mentor.get().equals(mentee.get())) {
                return done(this.replies.message(MessageKeys.MENTOR_SELF));
            }
            return this.mentors.add(mentor.get(), mentee.get(), Optional.of(manager.getUniqueId()))
                    .thenApply(added -> this.replies.mentorAdded(added, mentorName, menteeName));
        })).thenAcceptAsync(reply -> replyAndReopen(manager, reply), this.mainThread)
                .exceptionally(thrown -> failed(manager, thrown));
    }

    private void remove(@NotNull Player manager, @NotNull MentorRow row) {
        this.mentors.remove(row.mentor(), row.mentee())
                .thenApply(removed -> this.replies.mentorRemoved(removed, row.mentorName(), row.menteeName()))
                .thenAcceptAsync(reply -> replyAndReopen(manager, reply), this.mainThread)
                .exceptionally(thrown -> failed(manager, thrown));
    }

    private void replyAndReopen(@NotNull Player manager, @NotNull Component reply) {
        if (manager.isOnline()) {
            manager.sendMessage(reply);
            open(manager);
        }
    }

    private static @NotNull CompletableFuture<Component> done(@NotNull Component reply) {
        return CompletableFuture.completedFuture(reply);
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
