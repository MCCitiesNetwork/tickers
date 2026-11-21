package com.minecraftcitiesnetwork.tickers.network;

import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/** Carries ticket events and duty changes to every server on the network, this one included. */
public interface EventBus {

    /**
     * Publishes an event. Listeners on this server are called before this returns; other
     * servers receive it shortly after. Only the server whose change won publishes.
     */
    void publish(@NotNull TicketEventMessage message);

    /** Adds a listener for events from any server. It may be called from any thread. */
    void subscribe(@NotNull Consumer<TicketEventMessage> listener);

    /** Publishes a duty change the same way. Only the server whose change won publishes. */
    void publishDuty(@NotNull DutyMessage message);

    /** Adds a listener for duty changes from any server. It may be called from any thread. */
    void subscribeDuty(@NotNull Consumer<DutyMessage> listener);
}
