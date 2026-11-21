package com.minecraftcitiesnetwork.tickers.webhooks;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/** Decides which webhooks an event goes to, and renders what is posted. */
public final class WebhookDispatcher {

    private final AtomicReference<WebhookSettings> settings;
    private final WebhookSender sender;

    public WebhookDispatcher(@NotNull AtomicReference<WebhookSettings> settings, @NotNull WebhookSender sender) {
        this.settings = settings;
        this.sender = sender;
    }

    /**
     * @param localOrigin whether the event happened on this server. Every server sees every
     *                    event, so only the one it happened on posts it.
     * @return how many posts were started
     */
    public int dispatch(@NotNull String event, boolean localOrigin, @NotNull Map<String, String> values) {
        if (!localOrigin) {
            return 0;
        }
        WebhookSettings current = this.settings.get();
        String template = current.templates().get(event);
        if (template == null) {
            return 0;
        }
        int started = 0;
        for (Webhook webhook : current.webhooks()) {
            if (webhook.url().isPresent() && webhook.events().contains(event)) {
                this.sender.send(webhook.name(), webhook.url().get(), TemplateRenderer.render(template, values));
                started++;
            }
        }
        return started;
    }
}
