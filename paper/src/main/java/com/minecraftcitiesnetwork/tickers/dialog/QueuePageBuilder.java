package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.ticket.QueueEntry;
import com.minecraftcitiesnetwork.tickers.ticket.QueuePage;
import com.minecraftcitiesnetwork.tickers.ticket.Times;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

/** Builds the queue dialog's rows and paging from a page of the queue. */
public final class QueuePageBuilder {

    private final MessageContainer messages;

    public QueuePageBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /** @param names the owners' current names, looked up once for the whole page */
    public @NotNull QueuePageModel build(@NotNull QueuePage page, @NotNull Map<UUID, Optional<String>> names,
                                         @NotNull HelpMenuSettings menu, @NotNull TicketSettings settings) {
        List<QueueRow> rows = new ArrayList<>();
        for (QueueEntry entry : page.entries()) {
            Ticket ticket = entry.ticket();
            boolean suspended = ticket.stage() == TicketStage.SUSPENDED;
            TagResolver[] placeholders = {
                    MessageContainer.value("position", String.valueOf(entry.position())),
                    MessageContainer.markup("online", this.messages.messageFor(
                            entry.ownerOnline() ? MessageKeys.LIST_ONLINE : MessageKeys.LIST_OFFLINE)),
                    MessageContainer.value("owner", Names.display(ticket.owner(), names)),
                    MessageContainer.markup("category", menu.categoryLabel(ticket.category()))
            };
            Component label = this.messages.messageFor(
                    suspended ? MessageKeys.DIALOG_QUEUE_ROW_SUSPENDED : MessageKeys.DIALOG_QUEUE_ROW, placeholders);
            Component tooltip = this.messages.messageFor(MessageKeys.DIALOG_QUEUE_ROW_TOOLTIP,
                    MessageContainer.value("time", Times.format(ticket.openedTime(), settings.zone())),
                    MessageContainer.value("server", entry.ownerServer().orElseGet(
                            () -> this.messages.plaintextMessageFor(MessageKeys.LIST_NO_SERVER))),
                    // value(): the description is what a player typed, so it is never parsed.
                    MessageContainer.value("description", ticket.description()));
            rows.add(new QueueRow(ticket.id(), label, tooltip, !suspended));
        }
        Component subtitle = rows.isEmpty() ? this.messages.messageFor(MessageKeys.DIALOG_QUEUE_EMPTY)
                : this.messages.messageFor(MessageKeys.DIALOG_QUEUE_PAGE,
                        MessageContainer.value("page", String.valueOf(page.page())),
                        MessageContainer.value("pages", String.valueOf(page.pages())));
        return new QueuePageModel(this.messages.messageFor(MessageKeys.DIALOG_QUEUE_TITLE), subtitle, rows,
                page.page() > 1 ? Optional.of(page.page() - 1) : Optional.empty(),
                page.page() < page.pages() ? Optional.of(page.page() + 1) : Optional.empty());
    }
}
