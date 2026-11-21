package com.minecraftcitiesnetwork.tickers.type;

import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.storage.SqlSessionWrapper;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A report about another player. One open report per reporter and reported player, so a player
 * may hold a help ticket and reports about several players at once. The reported player is
 * never told.
 */
public final class ReportType implements TicketType<ReportDetails> {

    public static final String ID = "report";
    public static final String REPORTED_FIELD = "reported";
    public static final String DESCRIPTION_FIELD = "description";

    private final DescriptionRules rules;

    ReportType(@NotNull DescriptionRules rules) {
        this.rules = rules;
    }

    @Override
    public @NotNull String id() {
        return ID;
    }

    @Override
    public @NotNull List<TypeField> fields(boolean descriptionRequired) {
        // A report with no description gives staff nothing to act on, so it is always required.
        return List.of(new TypeField.PlayerField(REPORTED_FIELD, MessageKeys.DIALOG_REPORT_PLAYER_LABEL),
                new TypeField.TextField(DESCRIPTION_FIELD, MessageKeys.DIALOG_DESCRIPTION_LABEL, true));
    }

    @Override
    public @NotNull Validation<ReportDetails> validate(@NotNull OpenRequest request) {
        UUID reported = request.players().get(REPORTED_FIELD);
        if (reported == null) {
            throw new IllegalArgumentException("the host must resolve the reported player before validating");
        }
        if (reported.equals(request.owner())) {
            return new Validation.Invalid<>(MessageKeys.REPORT_SELF);
        }
        String raw = request.text().getOrDefault(DESCRIPTION_FIELD, "");
        Optional<String> problem = this.rules.problem(raw, true);
        if (problem.isPresent()) {
            return new Validation.Invalid<>(problem.get());
        }
        return new Validation.Valid<>(new ReportDetails(reported), this.rules.clean(raw));
    }

    @Override
    public @NotNull Optional<String> limitKey(@NotNull UUID owner, @NotNull ReportDetails details) {
        return Optional.of(ID + ":" + owner + ":" + details.reported());
    }

    @Override
    public @NotNull String alreadyOpenKey() {
        return MessageKeys.REPORT_ALREADY_OPEN;
    }

    @Override
    public void insertDetails(@NotNull SqlSessionWrapper session, long ticketId, @NotNull ReportDetails details) {
        session.ticketReportMapper().insert(ticketId, details.reported());
    }

    @Override
    public @NotNull Optional<ReportDetails> loadDetails(@NotNull SqlSessionWrapper session, long ticketId) {
        return session.ticketReportMapper().selectReported(ticketId).map(ReportDetails::new);
    }

    @Override
    public @NotNull Map<String, String> eventData(@NotNull ReportDetails details) {
        return Map.of(REPORTED_FIELD, details.reported().toString());
    }
}
