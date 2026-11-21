package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.collab.EscalationCandidate;
import com.minecraftcitiesnetwork.tickers.collab.EscalationOptions;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EscalateBuilderTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final EscalateBuilder builder = new EscalateBuilder(this.messages);

    @Test
    void candidatesAreListedByNameWithTheirServerInTheOrderGiven() {
        UUID owner = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Ticket ticket = new Ticket(7, "help", "question", owner, "", "lobby", Instant.EPOCH, TicketStage.IN_PROGRESS,
                Optional.of(UUID.randomUUID()));
        EscalationOptions.Available available = new EscalationOptions.Available(ticket,
                new Tier("moderator", "<aqua>Moderator", "tickers.tier.moderator"),
                List.of(new EscalationCandidate(first, "survival"), new EscalationCandidate(second, "lobby")));
        Component tier = Component.text("Moderator");

        EscalateModel model = this.builder.build(available, tier, Map.of(owner, Optional.of("Steve"),
                first, Optional.of("Senior"), second, Optional.empty()));

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_TITLE), model.title());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_BODY,
                MessageContainer.markup("tier", tier), MessageContainer.value("owner", "Steve")), model.body());
        Assertions.assertEquals(List.of(first, second), model.rows().stream().map(EscalateRow::staff).toList());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_CANDIDATE,
                        MessageContainer.value("staff", "Senior"), MessageContainer.value("server", "survival")),
                model.rows().getFirst().label());
    }
}
