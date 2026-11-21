package com.minecraftcitiesnetwork.tickers.storage;

import java.io.Closeable;
import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

/** Typed access to the mappers of one unit of work. Always used in try-with-resources. */
public interface SqlSessionWrapper extends Closeable {

    @NotNull SqlSession session();

    @Override
    void close();
}
