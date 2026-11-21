package com.minecraftcitiesnetwork.tickers.network;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** An event bus that reaches only this server. The Redis bus delivers locally through it too. */
public final class LocalEventBus implements EventBus {

    private final List<Consumer<TicketEventMessage>> listeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<DutyMessage>> dutyListeners = new CopyOnWriteArrayList<>();
    private final Logger logger;

    public LocalEventBus(@NotNull Logger logger) {
        this.logger = logger;
    }

    @Override
    public void publish(@NotNull TicketEventMessage message) {
        for (Consumer<TicketEventMessage> listener : this.listeners) {
            try {
                listener.accept(message);
            } catch (RuntimeException ex) {
                // One listener failing must not cost the others the event.
                this.logger.log(Level.SEVERE, "A ticket event listener failed on " + message.type() + ".", ex);
            }
        }
    }

    @Override
    public void subscribe(@NotNull Consumer<TicketEventMessage> listener) {
        this.listeners.add(listener);
    }

    @Override
    public void publishDuty(@NotNull DutyMessage message) {
        for (Consumer<DutyMessage> listener : this.dutyListeners) {
            try {
                listener.accept(message);
            } catch (RuntimeException ex) {
                this.logger.log(Level.SEVERE, "A duty listener failed.", ex);
            }
        }
    }

    @Override
    public void subscribeDuty(@NotNull Consumer<DutyMessage> listener) {
        this.dutyListeners.add(listener);
    }
}
