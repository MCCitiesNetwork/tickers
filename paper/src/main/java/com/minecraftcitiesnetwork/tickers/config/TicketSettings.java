package com.minecraftcitiesnetwork.tickers.config;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** settings.yml. Reloadable. */
@ConfigSerializable
public record TicketSettings(
        @Setting("types") @Required @NotNull Map<String, TypeSettings> types,
        @Setting("description") @Required @NotNull DescriptionSettings description,
        @Setting("auto-teleport") boolean autoTeleport,
        @Setting("invulnerability") boolean invulnerability,
        @Setting("new-ticket-sound") @Required @NotNull String newTicketSound,
        @Setting("block-without-staff") boolean blockWithoutStaff,
        @Setting("join-notice") boolean joinNotice,
        @Setting("time-zone") @Required @NotNull String timeZone,
        @Setting("reject-reasons") @Required @NotNull List<String> rejectReasons,
        @Setting("queue-page-size") int queuePageSize,
        @Setting("credit-mode") @Required @NotNull CreditMode creditMode,
        @Setting("review") @Required @NotNull ReviewSettings review
) {
    private static final int DEFAULT_QUEUE_PAGE_SIZE = 8;
    private static final TypeSettings NO_COOLDOWN = new TypeSettings(0);

    public TicketSettings {
        types = Map.copyOf(types);
        rejectReasons = List.copyOf(rejectReasons);
        if (queuePageSize <= 0) {
            queuePageSize = DEFAULT_QUEUE_PAGE_SIZE;
        }
        // Fails the load on a bad zone, rather than on the first stats query.
        ZoneId.of(timeZone);
    }

    public @NotNull ZoneId zone() {
        return ZoneId.of(this.timeZone);
    }

    /** The settings of one ticket type; a type with no block has no cooldown. */
    public @NotNull TypeSettings type(@NotNull String id) {
        return this.types.getOrDefault(id, NO_COOLDOWN);
    }
}
