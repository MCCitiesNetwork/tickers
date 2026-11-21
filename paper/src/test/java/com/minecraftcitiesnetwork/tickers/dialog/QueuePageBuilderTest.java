package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.ticket.QueueEntry;
import com.minecraftcitiesnetwork.tickers.ticket.QueuePage;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class QueuePageBuilderTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final QueuePageBuilder builder = new QueuePageBuilder(this.messages);
    private final UUID owner = UUID.randomUUID();

    @Test
    void aRowShowsThePlaceOwnerCategoryAndItsTooltipTheDescriptionAsTyped() {
        QueueEntry entry = new QueueEntry(ticket(TicketStage.WAITING, "<red>help"), 3, true, Optional.of("survival"));

        QueuePageModel model = this.builder.build(new QueuePage(List.of(entry), 1, 1),
                Map.of(this.owner, Optional.of("Steve")), TestMenus.shipped(), TestSettings.defaults());

        QueueRow row = model.rows().getFirst();
        Assertions.assertEquals(7, row.ticketId());
        Assertions.assertEquals("#3 ● Steve · Question", plain(row.label()));
        Assertions.assertTrue(plain(row.tooltip()).contains("on survival"), plain(row.tooltip()));
        Assertions.assertTrue(plain(row.tooltip()).contains("<red>help"), plain(row.tooltip()));
        Assertions.assertTrue(row.canClaim());
    }

    @Test
    void aSuspendedTicketCannotBeClaimedFromTheQueue() {
        QueueEntry entry = new QueueEntry(ticket(TicketStage.SUSPENDED, ""), 1, false, Optional.empty());

        QueuePageModel model = this.builder.build(new QueuePage(List.of(entry), 1, 1), Map.of(), TestMenus.shipped(),
                TestSettings.defaults());

        Assertions.assertFalse(model.rows().getFirst().canClaim());
        Assertions.assertTrue(plain(model.rows().getFirst().label()).contains("suspended"));
    }

    @Test
    void theFirstPageHasNoPreviousAndTheLastPageHasNoNext() {
        QueuePage first = new QueuePage(List.of(), 1, 3);
        QueuePage middle = new QueuePage(List.of(), 2, 3);
        QueuePage last = new QueuePage(List.of(), 3, 3);

        Assertions.assertEquals(Optional.empty(), build(first).previousPage());
        Assertions.assertEquals(Optional.of(2), build(first).nextPage());
        Assertions.assertEquals(Optional.of(1), build(middle).previousPage());
        Assertions.assertEquals(Optional.of(3), build(middle).nextPage());
        Assertions.assertEquals(Optional.empty(), build(last).nextPage());
    }

    private @NotNull QueuePageModel build(@NotNull QueuePage page) {
        return this.builder.build(page, Map.of(), TestMenus.shipped(), TestSettings.defaults());
    }

    private @NotNull Ticket ticket(@NotNull TicketStage stage, @NotNull String description) {
        return new Ticket(7, "help", "question", this.owner, description, "lobby", Instant.parse("2026-11-21T10:00:00Z"),
                stage, Optional.empty());
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
