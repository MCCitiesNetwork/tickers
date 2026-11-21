package com.minecraftcitiesnetwork.tickers.message;

import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessagesLoadTest {

    @Test
    void theOperatorsWordingWinsAndAMissingKeyFallsBackToTheShippedOne(@TempDir Path dataFolder) throws IOException {
        Files.writeString(dataFolder.resolve("messages.yml"), "cancel:\n  done: 'mine'\n");
        Messages messages = new Messages(new ConfigFiles(dataFolder,
                name -> getClass().getResourceAsStream("/" + name), Logger.getLogger("test")));

        messages.reload(name -> getClass().getResourceAsStream("/" + name));

        Assertions.assertEquals("mine", messages.container().miniMessageFormattedFor(MessageKeys.CANCEL_DONE));
        Assertions.assertNotEquals(MessageKeys.CANCEL_NONE,
                messages.container().miniMessageFormattedFor(MessageKeys.CANCEL_NONE));
    }
}
