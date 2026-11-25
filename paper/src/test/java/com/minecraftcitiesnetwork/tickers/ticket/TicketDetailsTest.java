package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.ReportDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketDetailsTest extends AbstractDatabaseTest {

    @Test
    void aReportsDataNamesWhoWasReportedAndAHelpTicketsIsEmpty() {
        TicketTypes types = new TicketTypes(new DescriptionRules(new AtomicReference<>(TestSettings.defaults())));
        TicketTransitions transitions = new TicketTransitions(database, Clock.systemUTC(),
                new AtomicReference<>(TestSettings.defaults()), new AtomicReference<>(TestShops.shipped()));
        TicketDetails details = new TicketDetails(new TicketRepository(database), types, Runnable::run,
                Logger.getLogger("test"));
        UUID reported = UUID.randomUUID();
        Ticket report = ((OpenResult.Opened) transitions.open(types.report(), new ReportDetails(reported),
                UUID.randomUUID(), "report", "griefing", "lobby", 0)).ticket();
        Ticket help = ((OpenResult.Opened) transitions.open(types.help(), new HelpDetails(), UUID.randomUUID(),
                "question", "", "lobby", 0)).ticket();

        Assertions.assertEquals(Map.of("reported", reported.toString()), details.of(report).join());
        Assertions.assertEquals(Map.of(), details.of(help).join());
    }
}
