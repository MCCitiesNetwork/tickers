package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.config.CreditMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Decides who is credited with a resolved ticket. */
public final class CreditPolicy {

    public static final String ROLE_LEAD = "LEAD";
    public static final String ROLE_PRIOR_LEAD = "PRIOR_LEAD";
    public static final String ROLE_HELPER = "HELPER";
    public static final String ROLE_REJECTER = "REJECTER";

    private CreditPolicy() {
    }

    /** One row of a ticket's handler history: a staff member and the role they held, LEAD or HELPER. */
    public record HandlerRow(@NotNull UUID staff, @NotNull String role) {
    }

    /** A staff member to credit, and the role they are credited in. */
    public record Credit(@NotNull UUID staff, @NotNull String role) {
    }

    /**
     * Who is credited with a resolved ticket. Each staff member is credited once, in the highest
     * role they held: the lead who closed it, then anyone who led it earlier, then helpers.
     *
     * @param handlers    every handler row the ticket ever had
     * @param currentLead the staff member who closed it
     */
    public static @NotNull List<Credit> resolved(@NotNull List<HandlerRow> handlers, @NotNull UUID currentLead,
                                                 @NotNull CreditMode mode) {
        List<Credit> credits = new ArrayList<>();
        credits.add(new Credit(currentLead, ROLE_LEAD));
        if (mode == CreditMode.LEAD_ONLY) {
            return credits;
        }
        Set<UUID> ledBefore = new LinkedHashSet<>();
        Set<UUID> everyone = new LinkedHashSet<>();
        for (HandlerRow row : handlers) {
            everyone.add(row.staff());
            if (ROLE_LEAD.equals(row.role())) {
                ledBefore.add(row.staff());
            }
        }
        for (UUID staff : everyone) {
            if (!staff.equals(currentLead)) {
                credits.add(new Credit(staff, ledBefore.contains(staff) ? ROLE_PRIOR_LEAD : ROLE_HELPER));
            }
        }
        return credits;
    }
}
