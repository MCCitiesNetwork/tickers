package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** The chat channel each player was in before ticket chat. Every method blocks. */
public final class ChatReturnStore {

    private final MariaDatabase database;

    public ChatReturnStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /** Remembers the channel unless one is already remembered: the first is the one to go back to. */
    public void saveIfAbsent(@NotNull UUID player, @NotNull String channel) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            session.chatReturnMapper().insertIfAbsent(player, channel);
        }
    }

    /** Reads and forgets the remembered channel, in one transaction. */
    public @NotNull Optional<String> take(@NotNull UUID player) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            Optional<String> channel = session.chatReturnMapper().select(player);
            if (channel.isPresent() && session.chatReturnMapper().delete(player) == 0) {
                // Another server took it between the two statements.
                return Optional.empty();
            }
            session.session().commit();
            return channel;
        }
    }
}
