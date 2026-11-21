package com.minecraftcitiesnetwork.tickers.type;

import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Every ticket type the plugin has. Adding a type means adding its class and a line here. */
public final class TicketTypes {

    private final HelpType help;
    private final ReportType report;

    public TicketTypes(@NotNull DescriptionRules rules) {
        this.help = new HelpType(rules);
        this.report = new ReportType(rules);
    }

    public @NotNull HelpType help() {
        return this.help;
    }

    public @NotNull ReportType report() {
        return this.report;
    }

    public @NotNull Optional<TicketType<?>> byId(@NotNull String id) {
        return switch (id) {
            case HelpType.ID -> Optional.of(this.help);
            case ReportType.ID -> Optional.of(this.report);
            default -> Optional.empty();
        };
    }
}
