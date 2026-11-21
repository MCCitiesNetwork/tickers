package com.minecraftcitiesnetwork.tickers.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One ticket event as it travels between servers.
 *
 * @param originServer the server where it happened
 * @param ticket       the ticket just after the event
 * @param actor        who caused it; empty for the console or the system
 * @param actorName    the actor's name at that moment. They were online on the origin server, so
 *                     it is known without a lookup. Used for this delivery only, never stored.
 * @param waitingCount how many tickets were waiting just after the event
 * @param data         anything specific to the event type, such as a rejection's {@code reason}
 */
public record TicketEventMessage(@NotNull TicketEventType type, @NotNull String originServer, @NotNull Ticket ticket,
                                 @NotNull Optional<UUID> actor, @NotNull Optional<String> actorName,
                                 int waitingCount, @NotNull Map<String, String> data) {

    public static final String REASON = "reason";
    /** On a closed or rejected event: the UUIDs credited with the ticket, comma-separated. */
    public static final String CREDITED = "credited";
    /** On a points-earned event: who earned them, how many, and their balance afterwards. */
    public static final String STAFF = "staff";
    public static final String POINTS = "points";
    public static final String BALANCE = "balance";

    public TicketEventMessage {
        data = Map.copyOf(data);
    }

    public @NotNull String toJson() {
        JsonObject ticketJson = new JsonObject();
        ticketJson.addProperty("id", this.ticket.id());
        ticketJson.addProperty("type", this.ticket.type());
        ticketJson.addProperty("category", this.ticket.category());
        ticketJson.addProperty("owner", this.ticket.owner().toString());
        ticketJson.addProperty("description", this.ticket.description());
        ticketJson.addProperty("originServer", this.ticket.originServer());
        ticketJson.addProperty("openedTime", this.ticket.openedTime().toString());
        ticketJson.addProperty("stage", this.ticket.stage().name());
        this.ticket.lead().ifPresent(lead -> ticketJson.addProperty("lead", lead.toString()));

        JsonObject dataJson = new JsonObject();
        this.data.forEach(dataJson::addProperty);

        JsonObject json = new JsonObject();
        json.addProperty("type", this.type.name());
        json.addProperty("originServer", this.originServer);
        json.add("ticket", ticketJson);
        this.actor.ifPresent(uuid -> json.addProperty("actor", uuid.toString()));
        this.actorName.ifPresent(name -> json.addProperty("actorName", name));
        json.addProperty("waitingCount", this.waitingCount);
        json.add("data", dataJson);
        return json.toString();
    }

    /**
     * @throws RuntimeException if the text is not a message this version understands, for example
     *                          one from a newer server with an event type this one lacks
     */
    public static @NotNull TicketEventMessage fromJson(@NotNull String raw) {
        JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
        JsonObject ticketJson = json.getAsJsonObject("ticket");
        Ticket ticket = new Ticket(ticketJson.get("id").getAsLong(), ticketJson.get("type").getAsString(),
                ticketJson.get("category").getAsString(), UUID.fromString(ticketJson.get("owner").getAsString()),
                ticketJson.get("description").getAsString(), ticketJson.get("originServer").getAsString(),
                Instant.parse(ticketJson.get("openedTime").getAsString()),
                TicketStage.valueOf(ticketJson.get("stage").getAsString()),
                ticketJson.has("lead") ? Optional.of(UUID.fromString(ticketJson.get("lead").getAsString()))
                        : Optional.empty());
        Map<String, String> data = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("data").entrySet()) {
            data.put(entry.getKey(), entry.getValue().getAsString());
        }
        return new TicketEventMessage(TicketEventType.valueOf(json.get("type").getAsString()),
                json.get("originServer").getAsString(), ticket,
                json.has("actor") ? Optional.of(UUID.fromString(json.get("actor").getAsString())) : Optional.empty(),
                json.has("actorName") ? Optional.of(json.get("actorName").getAsString()) : Optional.empty(),
                json.get("waitingCount").getAsInt(), data);
    }
}
