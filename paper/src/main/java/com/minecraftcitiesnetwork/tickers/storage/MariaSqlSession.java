package com.minecraftcitiesnetwork.tickers.storage;

import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

public record MariaSqlSession(@NotNull SqlSession session) implements SqlSessionWrapper {

    @Override
    public void close() {
        this.session.close();
    }
}
