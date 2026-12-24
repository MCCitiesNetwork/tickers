package com.minecraftcitiesnetwork.tickers.notifications;

import org.jetbrains.annotations.NotNull;

/**
 * The kinds of notification, as people see them in their preferences. Each is a category in
 * player-notifications holding one notification type of the same name.
 */
public enum NoticeKind {
    NEW("tickers-new", "New tickets", "A player opened a ticket (staff)."),
    CLAIMED("tickers-claimed", "Ticket claimed or transferred", "Someone started handling your ticket."),
    HOLD("tickers-hold", "Ticket updates while on hold", "Your ticket was put on hold or returned to the queue."),
    CLOSED("tickers-closed", "Ticket closed", "Your ticket was resolved."),
    ENDED("tickers-ended", "Ticket dropped or rejected", "Your ticket was dropped, rejected or removed."),
    ESCALATION("tickers-escalation", "Escalations", "A ticket was escalated to your tier, or to you (staff).");

    private final String key;
    private final String label;
    private final String description;

    NoticeKind(@NotNull String key, @NotNull String label, @NotNull String description) {
        this.key = key;
        this.label = label;
        this.description = description;
    }

    /** Whether it is worth finding in the inbox later, even for someone who was told at the time. */
    public boolean keptInInbox() {
        return this == CLOSED || this == ENDED;
    }

    /** The category key, which is also the notification type. */
    public @NotNull String key() {
        return this.key;
    }

    public @NotNull String label() {
        return this.label;
    }

    public @NotNull String description() {
        return this.description;
    }
}
