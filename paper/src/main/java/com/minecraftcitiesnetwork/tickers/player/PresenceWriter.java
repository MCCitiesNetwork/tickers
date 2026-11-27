package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Writes this server's presence to the network, in the background.
 *
 * <p>It keeps only the latest state of each player and writes what has changed in one go. So a
 * quit can never be written before the join or heartbeat that came first, and when Redis is slow
 * the work waiting is bounded by the number of players, not by how long it has been slow.
 *
 * <p>Only a join takes a player from another server. A heartbeat or a duty change was read a
 * moment ago and may be written late, after the player has joined somewhere else, so those are
 * written only while the player is absent or still recorded here. A quit removes a player only
 * while they are still recorded here.
 *
 * <p>A join that could not be written is kept and tried again with the next change, which the
 * heartbeat brings within seconds. If the server the player came from has crashed, its entry
 * would otherwise stand until it ran out, and no heartbeat may replace it.
 *
 * <p>What it cannot rule out is a join's own write arriving late, after the player has gone on to
 * another server and that server's join has been written: for that the write must be delayed in
 * the network for longer than the player's whole stay. The heartbeat puts it right, which is why
 * the heartbeat must run well inside the away debounce.
 *
 * <p>Call it from the main thread, which is where the order of joins and quits is known.
 */
public final class PresenceWriter {

    private final Presence presence;
    private final String serverId;
    private final Executor ioExecutor;
    private final LoggedTasks tasks;
    /** Guards {@link #pending}, {@link #writing} and {@link #closed}. */
    private final Object stateLock = new Object();
    /** Held while writing, so that closing waits for a write that is going out. */
    private final Object writeLock = new Object();
    private Map<UUID, Change> pending = new HashMap<>();
    private boolean writing;
    private boolean closed;

    /** What is waiting to be written for one player. */
    private sealed interface Change {

        /** Present here, whatever any other server says. */
        record Joined(@NotNull PresenceEntry entry) implements Change {
        }

        /** Present here, unless another server has claimed them since. */
        record Refreshed(@NotNull PresenceEntry entry) implements Change {
        }

        record Left() implements Change {
        }
    }

    /** @param ioExecutor runs the writes, which block on the network */
    public PresenceWriter(@NotNull Presence presence, @NotNull String serverId, @NotNull Executor ioExecutor,
                          @NotNull Logger logger) {
        this.presence = presence;
        this.serverId = serverId;
        this.ioExecutor = ioExecutor;
        this.tasks = new LoggedTasks(ioExecutor, logger);
    }

    public void joined(@NotNull UUID player, @NotNull PresenceEntry entry) {
        change(Map.of(player, new Change.Joined(entry)));
    }

    /** A heartbeat, or a change to what is recorded about players who are already here. */
    public void refresh(@NotNull Map<UUID, PresenceEntry> present) {
        Map<UUID, Change> refreshed = new HashMap<>();
        present.forEach((player, entry) -> refreshed.put(player, new Change.Refreshed(entry)));
        change(refreshed);
    }

    public void left(@NotNull UUID player) {
        change(Map.of(player, new Change.Left()));
    }

    /**
     * Stops writing for good and removes the given players from this server. It waits for the
     * step of a write that is going out, so nothing written late can bring them back. Blocks on the
     * network, for one or two timeouts at most.
     */
    public void close(@NotNull Collection<UUID> players) {
        synchronized (this.stateLock) {
            this.closed = true;
        }
        // Unreachable, each attempt would hold the server's shutdown for a timeout, and the
        // entries expire by themselves.
        if (!this.presence.healthy()) {
            return;
        }
        synchronized (this.writeLock) {
            this.presence.removeFrom(this.serverId, players);
        }
    }

    private void change(@NotNull Map<UUID, Change> changes) {
        synchronized (this.stateLock) {
            if (this.closed || changes.isEmpty()) {
                return;
            }
            changes.forEach((player, change) -> this.pending.merge(player, change, PresenceWriter::latest));
            if (this.writing) {
                // The write under way picks these up when it has finished the last lot.
                return;
            }
            this.writing = true;
        }
        try {
            this.ioExecutor.execute(this::writePending);
        } catch (RejectedExecutionException ex) {
            // The pool is shutting down with the plugin.
            synchronized (this.stateLock) {
                this.writing = false;
            }
        }
    }

    /**
     * The newer change wins, except that a refresh only says "still here, with this entry". On
     * top of a join not yet written it brings the join's entry up to date, and on top of a quit it
     * is out of date: a player who really came back arrives as a join.
     */
    private static @NotNull Change latest(@NotNull Change waiting, @NotNull Change newer) {
        if (!(newer instanceof Change.Refreshed refreshed)) {
            return newer;
        }
        return switch (waiting) {
            case Change.Joined ignored -> new Change.Joined(refreshed.entry());
            case Change.Left left -> left;
            case Change.Refreshed ignored -> newer;
        };
    }

    private void writePending() {
        while (true) {
            Map<UUID, Change> changes;
            synchronized (this.stateLock) {
                if (this.pending.isEmpty()) {
                    this.writing = false;
                    return;
                }
                changes = this.pending;
                this.pending = new HashMap<>();
            }
            Map<UUID, Change> unwritten = new HashMap<>();
            // Redis being unreachable is not thrown, so not logged here: the connection reports that itself.
            this.tasks.guard("write who is on this server", () -> write(changes, unwritten));
            if (!unwritten.isEmpty()) {
                synchronized (this.stateLock) {
                    // Under anything that has come in since, which is newer.
                    unwritten.forEach((player, change) -> this.pending.merge(player, change,
                            (newer, failed) -> latest(failed, newer)));
                    // Not straight away, which could mean one timeout after another. The next change
                    // starts the next try, and the heartbeat is one.
                    this.writing = false;
                }
                return;
            }
        }
    }

    /**
     * @param unwritten filled with the changes that must be tried again. Only joins: a join is the
     *                  one write that takes a player from another server, so nothing else makes up
     *                  for a lost one. A lost refresh is repeated by the next heartbeat, and a lost
     *                  quit by the entry running out.
     */
    private void write(@NotNull Map<UUID, Change> changes, @NotNull Map<UUID, Change> unwritten) {
        Map<UUID, PresenceEntry> joined = new HashMap<>();
        Map<UUID, PresenceEntry> refreshed = new HashMap<>();
        List<UUID> left = new ArrayList<>();
        changes.forEach((player, change) -> {
            switch (change) {
                case Change.Joined join -> joined.put(player, join.entry());
                case Change.Refreshed refresh -> refreshed.put(player, refresh.entry());
                case Change.Left ignored -> left.add(player);
            }
        });
        // Three steps at most, however many players: each can wait for a timeout.
        if (!joined.isEmpty()) {
            // Unwritten until it is known to be written: the write may also throw.
            joined.forEach((player, entry) -> unwritten.put(player, new Change.Joined(entry)));
            if (step(() -> this.presence.touchAll(joined))) {
                unwritten.clear();
            }
        }
        if (!refreshed.isEmpty()) {
            step(() -> {
                this.presence.refreshAll(this.serverId, refreshed);
                return true;
            });
        }
        if (!left.isEmpty()) {
            step(() -> {
                this.presence.removeFrom(this.serverId, left);
                return true;
            });
        }
    }

    /**
     * One write, unless the writer has been closed. Closing waits for a step, never for a whole batch.
     *
     * @return whether there is nothing to try again: it was written, or the writer has been closed
     */
    private boolean step(@NotNull BooleanSupplier write) {
        synchronized (this.writeLock) {
            synchronized (this.stateLock) {
                if (this.closed) {
                    return true;
                }
            }
            return write.getAsBoolean();
        }
    }
}
