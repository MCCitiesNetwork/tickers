package com.minecraftcitiesnetwork.tickers.network;

import org.jetbrains.annotations.NotNull;

/**
 * Where a player is, as far as presence can tell. There are three answers, not two: a player
 * presence does not list is absent only once presence has settled. Before that they may simply
 * not have been reported yet.
 */
public sealed interface Whereabouts {

    /** They are listed. That is believed as soon as presence can be read. */
    record Present(@NotNull PresenceEntry entry) implements Whereabouts {
    }

    /** They are not listed, and everyone who is online has been. */
    record Absent() implements Whereabouts {
    }

    /** Presence cannot be read, or they are not listed and not everyone has been reported yet. */
    record Unknown() implements Whereabouts {
    }
}
