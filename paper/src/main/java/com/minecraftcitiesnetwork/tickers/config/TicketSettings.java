package com.minecraftcitiesnetwork.tickers.config;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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
        @Setting("credit-mode") @Nullable CreditMode creditMode,
        @Setting("hold") @Nullable HoldSettings hold,
        @Setting("away-debounce-seconds") long awayDebounceSeconds
) {
    private static final int DEFAULT_QUEUE_PAGE_SIZE = 8;
    private static final long DEFAULT_AWAY_DEBOUNCE_SECONDS = 15;
    private static final TypeSettings NO_COOLDOWN = new TypeSettings(0);

    public TicketSettings {
        types = Map.copyOf(types);
        // Added after the first settings file existed, so a file without it must still load:
        // an upgrade never breaks a server over a new key.
        if (creditMode == null) {
            creditMode = CreditMode.ALL_HANDLERS;
        }
        if (hold == null) {
            hold = HoldSettings.DEFAULTS;
        }
        if (awayDebounceSeconds <= 0) {
            awayDebounceSeconds = DEFAULT_AWAY_DEBOUNCE_SECONDS;
        }
        rejectReasons = List.copyOf(rejectReasons);
        if (queuePageSize <= 0) {
            queuePageSize = DEFAULT_QUEUE_PAGE_SIZE;
        }
        // Fails the load on a bad zone, rather than on the first stats query.
        ZoneId.of(timeZone);
    }

    /** Never null: a missing key means every handler is credited. */
    @Override
    public @NotNull CreditMode creditMode() {
        return this.creditMode;
    }

    /** Never null: a missing section means the default grace period and notice interval. */
    @Override
    public @NotNull HoldSettings hold() {
        return this.hold;
    }

    public @NotNull ZoneId zone() {
        return ZoneId.of(this.timeZone);
    }

    /** The settings of one ticket type; a type with no block has no cooldown. */
    public @NotNull TypeSettings type(@NotNull String id) {
        return this.types.getOrDefault(id, NO_COOLDOWN);
    }
}
