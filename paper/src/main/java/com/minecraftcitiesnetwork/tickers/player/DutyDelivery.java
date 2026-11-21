package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.LocalPlayers;
import com.minecraftcitiesnetwork.tickers.ticket.Times;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/**
 * What a duty change means for the staff member it is about, on the server they are on: their
 * presence is refreshed at once, and they are told when the change was not their own doing.
 */
public final class DutyDelivery {

    private final LocalPlayers players;
    private final MessageContainer messages;
    private final Consumer<UUID> refreshPresence;
    private final Clock clock;
    private final Executor mainThread;

    /** @param refreshPresence writes a local player's presence again, so it shows their new duty at once */
    public DutyDelivery(@NotNull LocalPlayers players, @NotNull MessageContainer messages,
                        @NotNull Consumer<UUID> refreshPresence, @NotNull Clock clock, @NotNull Executor mainThread) {
        this.players = players;
        this.messages = messages;
        this.refreshPresence = refreshPresence;
        this.clock = clock;
        this.mainThread = mainThread;
    }

    /** Safe from any thread. */
    public void deliver(@NotNull DutyMessage message) {
        this.mainThread.execute(() -> deliverNow(message));
    }

    private void deliverNow(@NotNull DutyMessage message) {
        UUID staff = message.staff();
        if (this.players.audience(staff).isEmpty()) {
            return;
        }
        this.refreshPresence.accept(staff);
        switch (message.cause()) {
            case SELF -> { }
            case EXPIRED -> send(staff, MessageKeys.DUTY_BACK);
            case OTHER -> message.offUntil().ifPresentOrElse(until -> this.players.audience(staff).ifPresent(
                    audience -> audience.sendMessage(this.messages.messageFor(MessageKeys.DUTY_SET_OFF,
                            MessageContainer.value("duration",
                                    Times.duration(Duration.between(this.clock.instant(), until)))))),
                    () -> send(staff, MessageKeys.DUTY_SET_ON));
        }
    }

    private void send(@NotNull UUID staff, @NotNull String key) {
        this.players.audience(staff).ifPresent(audience -> audience.sendMessage(this.messages.messageFor(key)));
    }
}
