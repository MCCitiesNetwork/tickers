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
 * @param expired      whether they are on duty again because their time ran out, not because
 *                     someone said so. They are told only then: otherwise they already have a reply.
 */
public record DutyMessage(@NotNull String originServer, @NotNull UUID staff, @NotNull Optional<Instant> offUntil,
                          boolean expired) {

    /** Marks a message on the shared channel as a duty message, not a ticket event. */
    static final String KIND = "duty";

    public @NotNull String toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", KIND);
        json.addProperty("originServer", this.originServer);
        json.addProperty("staff", this.staff.toString());
        this.offUntil.ifPresent(until -> json.addProperty("offUntil", until.toString()));
        json.addProperty("expired", this.expired);
        return json.toString();
    }

    /** @throws RuntimeException if the object is not a duty message this version understands */
    static @NotNull DutyMessage fromJson(@NotNull JsonObject json) {
        return new DutyMessage(json.get("originServer").getAsString(), UUID.fromString(json.get("staff").getAsString()),
                json.has("offUntil") ? Optional.of(Instant.parse(json.get("offUntil").getAsString())) : Optional.empty(),
                json.get("expired").getAsBoolean());
    }
}
