package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.config.CreditMode;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CreditPolicyTest {

    private final UUID lead = UUID.randomUUID();
    private final UUID helper = UUID.randomUUID();
    private final UUID earlier = UUID.randomUUID();
    private final List<CreditPolicy.HandlerRow> rows = List.of(new CreditPolicy.HandlerRow(this.earlier, "LEAD"),
            new CreditPolicy.HandlerRow(this.lead, "LEAD"), new CreditPolicy.HandlerRow(this.helper, "HELPER"));

    @Test
    void allHandlersCreditsEveryDistinctStaffWithTheirRole() {
        List<CreditPolicy.Credit> credits = CreditPolicy.resolved(this.rows, this.lead, CreditMode.ALL_HANDLERS);

        Assertions.assertEquals(Set.of(new CreditPolicy.Credit(this.lead, "LEAD"),
                new CreditPolicy.Credit(this.helper, "HELPER"),
                new CreditPolicy.Credit(this.earlier, "PRIOR_LEAD")), Set.copyOf(credits));
        Assertions.assertEquals(3, credits.size());
    }

    @Test
    void leadOnlyCreditsJustTheCurrentLead() {
        Assertions.assertEquals(List.of(new CreditPolicy.Credit(this.lead, "LEAD")),
                CreditPolicy.resolved(this.rows, this.lead, CreditMode.LEAD_ONLY));
    }

    @Test
    void aStaffMemberWithSeveralRowsIsCreditedOnceInTheirHighestRole() {
        // They helped, left, and later took the ticket over as its lead.
        List<CreditPolicy.HandlerRow> twice = List.of(new CreditPolicy.HandlerRow(this.lead, "HELPER"),
                new CreditPolicy.HandlerRow(this.lead, "LEAD"));

        Assertions.assertEquals(List.of(new CreditPolicy.Credit(this.lead, "LEAD")),
                CreditPolicy.resolved(twice, this.lead, CreditMode.ALL_HANDLERS));
    }
}
