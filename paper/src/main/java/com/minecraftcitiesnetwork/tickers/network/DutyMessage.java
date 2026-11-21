package com.minecraftcitiesnetwork.tickers.network;

import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A staff member went off duty or came back on, as it travels between servers. Every server
 * keeps its own copy of who is off duty, and this is what keeps the copies the same.
 *
 * @param originServer the server where it happened
 * @param offUntil     until when they are off duty; empty when they are on duty again
 * @param cause        why it changed, which decides whether the staff member needs telling
 */
public record DutyMessage(@NotNull String originServer, @NotNull UUID staff, @NotNull Optional<Instant> offUntil,
                          @NotNull Cause cause) {

    /** Why someone's duty changed. */
    public enum Cause {
        /** They did it themselves, and already have their reply. */
        SELF,
        /** Another staff member, or the console, did it. */
        OTHER,
        /** Their time off duty ran out. */
        EXPIRED
    }

    /** Marks a message on the shared channel as a duty message, not a ticket event. */
    static final String KIND = "duty";

    public @NotNull String toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", KIND);
        json.addProperty("originServer", this.originServer);
        json.addProperty("staff", this.staff.toString());
        this.offUntil.ifPresent(until -> json.addProperty("offUntil", until.toString()));
        json.addProperty("cause", this.cause.name());
        return json.toString();
    }

    /** @throws RuntimeException if the object is not a duty message this version understands */
    static @NotNull DutyMessage fromJson(@NotNull JsonObject json) {
        return new DutyMessage(json.get("originServer").getAsString(), UUID.fromString(json.get("staff").getAsString()),
                json.has("offUntil") ? Optional.of(Instant.parse(json.get("offUntil").getAsString())) : Optional.empty(),
                Cause.valueOf(json.get("cause").getAsString()));
    }
}
