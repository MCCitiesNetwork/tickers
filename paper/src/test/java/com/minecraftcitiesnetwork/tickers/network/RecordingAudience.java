package com.minecraftcitiesnetwork.tickers.network;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** A hand-written fake: records what it was sent. */
public final class RecordingAudience implements Audience {

    public final List<Component> received = new ArrayList<>();

    @Override
    public void sendMessage(@NotNull Component message) {
        this.received.add(message);
    }
}
