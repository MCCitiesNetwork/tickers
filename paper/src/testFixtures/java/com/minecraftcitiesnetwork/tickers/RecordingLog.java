package com.minecraftcitiesnetwork.tickers;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** A logger for tests that keeps what is logged instead of printing it. */
public final class RecordingLog {

    private final List<LogRecord> records = new CopyOnWriteArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();

    public RecordingLog() {
        this.logger.setUseParentHandlers(false);
        this.logger.setLevel(Level.ALL);
        this.logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                RecordingLog.this.records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    public @NotNull Logger logger() {
        return this.logger;
    }

    public @NotNull List<LogRecord> records() {
        return List.copyOf(this.records);
    }

    public @NotNull List<Level> levels() {
        return this.records.stream().map(LogRecord::getLevel).toList();
    }
}
