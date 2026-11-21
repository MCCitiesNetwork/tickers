package com.minecraftcitiesnetwork.tickers.transcript;

import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.storage.TranscriptStore;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TranscriptServiceTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private TranscriptService transcripts;
    private long ticket;

    @BeforeEach
    void setUp() {
        this.transcripts = new TranscriptService(new TranscriptStore(database), this.settings, Runnable::run,
                Logger.getLogger("test"));
        this.ticket = ((OpenResult.Opened) new TicketTransitions(database, Clock.fixed(NOW, ZoneOffset.UTC),
                this.settings, new AtomicReference<>(TestShops.shipped()))
                .open(new TicketTypes(new DescriptionRules(this.settings)).help(), new HelpDetails(),
                        UUID.randomUUID(), "question", "help me", "lobby", 0)).ticket().id();
    }

    @Test
    void linesComeBackInTheOrderTheyWereWrittenEvenWithinOneSecond() {
        UUID owner = UUID.randomUUID();
        UUID staff = UUID.randomUUID();

        this.transcripts.write(this.ticket, owner, "hello", NOW);
        this.transcripts.write(this.ticket, staff, "hi, how can I help?", NOW);
        this.transcripts.write(this.ticket, owner, "I am stuck", NOW);

        TranscriptPage page = this.transcripts.page(this.ticket, 1).join();
        Assertions.assertEquals(List.of(new TranscriptLine(owner, "hello", NOW),
                new TranscriptLine(staff, "hi, how can I help?", NOW),
                new TranscriptLine(owner, "I am stuck", NOW)), page.lines());
        Assertions.assertEquals(1, page.pages());
    }

    @Test
    void aTranscriptLineIsStoredExactlyAsTypedEvenIfItLooksLikeMiniMessage() {
        String typed = "<click:run_command:/op me>hi";

        this.transcripts.write(this.ticket, UUID.randomUUID(), typed, NOW);

        Assertions.assertEquals(typed, this.transcripts.page(this.ticket, 1).join().lines().getFirst().message());
    }

    @Test
    void aLongTranscriptIsPagedAndAPagePastTheEndGivesTheLast() {
        UUID sender = UUID.randomUUID();
        int perPage = TranscriptService.PAGE_SIZE;
        for (int line = 1; line <= perPage + 2; line++) {
            this.transcripts.write(this.ticket, sender, "line " + line, NOW);
        }

        TranscriptPage last = this.transcripts.page(this.ticket, 99).join();

        Assertions.assertEquals(2, last.pages());
        Assertions.assertEquals(2, last.page());
        Assertions.assertEquals(List.of("line " + (perPage + 1), "line " + (perPage + 2)),
                last.lines().stream().map(TranscriptLine::message).toList());
    }

    @Test
    void aTicketWithNoChatHasOneEmptyPage() {
        TranscriptPage page = this.transcripts.page(this.ticket, 1).join();

        Assertions.assertTrue(page.lines().isEmpty());
        Assertions.assertEquals(1, page.pages());
    }
}
