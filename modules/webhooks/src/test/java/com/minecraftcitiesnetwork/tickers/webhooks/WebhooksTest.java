package com.minecraftcitiesnetwork.tickers.webhooks;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.tickers.Await;
import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class WebhooksTest {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private final List<String> received = new CopyOnWriteArrayList<>();
    /** The status codes the fake Discord answers with, in order; then 204. */
    private final List<Integer> answers = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private URI url;
    private WebhookSender sender;

    @BeforeEach
    void setUp() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/hook", exchange -> {
            this.received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status = this.answers.isEmpty() ? 204 : this.answers.removeFirst();
            byte[] body = status == 429 ? "{\"retry_after\": 0.1}".getBytes(StandardCharsets.UTF_8) : new byte[0];
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        this.server.start();
        this.url = URI.create("http://127.0.0.1:" + this.server.getAddress().getPort() + "/hook");
        this.sender = new WebhookSender(this.executor, 20, Logger.getLogger("test"));
    }

    @AfterEach
    void tearDown() {
        this.server.stop(0);
        this.executor.shutdownNow();
    }

    private static @NotNull WebhookSettings settings(@NotNull String yaml) throws ConfigurateException {
        return WebhookSettings.read(YamlConfigurationLoader.builder()
                .source(() -> new BufferedReader(new StringReader(yaml))).build().load());
    }

    // --- templates

    @Test
    void aDescriptionWithQuotesAndNewlinesIsEscapedIntoValidJson() {
        String typed = "he said \"help\"\nline two \\ <id> \t end";

        String rendered = TemplateRenderer.render("{\"content\":\"#<id>: <description>\"}",
                Map.of("id", "7", "description", typed));

        JsonObject parsed = JsonParser.parseString(rendered).getAsJsonObject();
        // The text comes back exactly as typed, and a placeholder inside it is not filled in again.
        Assertions.assertEquals("#7: " + typed, parsed.get("content").getAsString());
    }

    @Test
    void aPlaceholderWithNoValueIsReplacedByNothing() {
        Assertions.assertEquals("{\"a\":\"\"}", TemplateRenderer.render("{\"a\":\"<reason>\"}", Map.of()));
    }

    // --- settings

    @Test
    void theBundledConfigParsesAndEveryTemplateIsValidJson() throws IOException {
        try (InputStream stream = WebhooksTest.class.getResourceAsStream("/config.yml")) {
            Assertions.assertNotNull(stream);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            WebhookSettings bundled = WebhookSettings.read(YamlConfigurationLoader.builder().source(() -> reader)
                    .build().load());

            Assertions.assertEquals(WebhookSettings.EVENTS, bundled.templates().keySet());
            Assertions.assertEquals(Optional.empty(), bundled.webhooks().getFirst().url());
            Map<String, String> values = Map.of("id", "1", "description", "a \"quoted\" line");
            bundled.templates().values().forEach(template ->
                    JsonParser.parseString(TemplateRenderer.render(template, values)).getAsJsonObject());
        }
    }

    @Test
    void anUnknownEventOrABadAddressIsRejectedNamingTheWebhook() {
        ConfigurateException event = Assertions.assertThrows(ConfigurateException.class, () -> settings("""
                webhooks:
                  log:
                    url: ""
                    events: [opend]
                templates:
                  opened: "{}"
                """));
        Assertions.assertTrue(event.getMessage().contains("webhooks.log") && event.getMessage().contains("opend"),
                event.getMessage());
        Assertions.assertThrows(ConfigurateException.class, () -> settings("""
                webhooks:
                  log:
                    url: "discord.com/api/webhooks/1/abc"
                    events: []
                """));
        Assertions.assertThrows(ConfigurateException.class, () -> settings("""
                webhooks:
                  log:
                    url: ""
                    events: [closed]
                templates:
                  opened: "{}"
                """));
    }

    // --- sending

    @Test
    void a429IsRetriedAfterItsRetryAfter() throws Exception {
        this.answers.add(429);

        Assertions.assertTrue(this.sender.send("log", this.url, "{\"content\":\"hi\"}").get(5, TimeUnit.SECONDS));

        Assertions.assertEquals(List.of("{\"content\":\"hi\"}", "{\"content\":\"hi\"}"), this.received);
    }

    @Test
    void aServerErrorIsRetriedThreeTimesThenGivenUp() throws Exception {
        this.answers.addAll(List.of(500, 502, 503, 500, 500));

        Assertions.assertFalse(this.sender.send("log", this.url, "{}").get(5, TimeUnit.SECONDS));

        Assertions.assertEquals(4, this.received.size());
    }

    @Test
    void aRetryThatCannotBeScheduledGivesUpInsteadOfLeavingThePostHanging() throws Exception {
        // The module's pool stops taking new work when the module stops; a retry is new work.
        ScheduledExecutorService stopping = (ScheduledExecutorService) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{ScheduledExecutorService.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("schedule")) {
                        throw new RejectedExecutionException("shutting down");
                    }
                    try {
                        return method.invoke(this.executor, arguments);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
        WebhookSender stoppingSender = new WebhookSender(stopping, 20, Logger.getLogger("test"));
        this.answers.add(500);

        Assertions.assertFalse(stoppingSender.send("log", this.url, "{}").get(5, TimeUnit.SECONDS));

        Assertions.assertEquals(1, this.received.size());
    }

    @Test
    void closingGivesUpOnAPostThatIsWaitingToBeTriedAgain() throws Exception {
        // A minute until the retry: the module stops long before it.
        WebhookSender patient = new WebhookSender(this.executor, 60_000, Logger.getLogger("test"));
        this.answers.add(500);
        CompletableFuture<Boolean> posted = patient.send("log", this.url, "{}");
        Assertions.assertTrue(Await.until(() -> !this.received.isEmpty()));
        // Long enough for the answer to be read and the retry to be put off.
        Thread.sleep(100);
        Assertions.assertFalse(posted.isDone());

        patient.close();

        // Not left for ever neither posted nor given up on.
        Assertions.assertFalse(posted.get(5, TimeUnit.SECONDS));
        Assertions.assertFalse(patient.send("log", this.url, "{}").get(5, TimeUnit.SECONDS));
        Assertions.assertEquals(1, this.received.size());
    }

    @Test
    void aPostThatFailsAfterTheSenderClosedLogsNothing() throws Exception {
        // Discord takes its time, and answers only after the module has stopped.
        CountDownLatch stopped = new CountDownLatch(1);
        CountDownLatch answered = new CountDownLatch(1);
        this.server.createContext("/slow", exchange -> {
            this.received.add("slow");
            try {
                stopped.await(5, TimeUnit.SECONDS);
                exchange.sendResponseHeaders(400, -1);
            } catch (InterruptedException | IOException ex) {
                // The sender hung up, which is what closing it is for.
            } finally {
                exchange.close();
                answered.countDown();
            }
        });
        RecordingLog log = new RecordingLog();
        WebhookSender stopping = new WebhookSender(this.executor, 20, log.logger());
        CompletableFuture<Boolean> posted = stopping.send("log", URI.create(this.url.toString().replace("/hook", "/slow")),
                "{}");
        Assertions.assertTrue(Await.until(() -> !this.received.isEmpty()));

        stopping.close();
        stopped.countDown();

        Assertions.assertFalse(posted.get(5, TimeUnit.SECONDS));
        Assertions.assertTrue(answered.await(5, TimeUnit.SECONDS));
        // Long enough for the refusal, or every retry of a request cut off, to have been logged.
        Thread.sleep(400);
        Assertions.assertEquals(List.of(), log.records());
    }

    @Test
    void aRefusedPostIsNotRetried() throws Exception {
        this.answers.add(400);

        Assertions.assertFalse(this.sender.send("log", this.url, "{}").get(5, TimeUnit.SECONDS));

        Assertions.assertEquals(1, this.received.size());
    }

    // --- dispatching

    @Test
    void onlyLocallyOriginatedEventsArePostedAndOnlyToWebhooksThatWantThem() throws Exception {
        WebhookSettings both = new WebhookSettings(List.of(
                new Webhook("log", Optional.of(this.url), Set.of("opened")),
                new Webhook("other", Optional.of(this.url), Set.of("closed"))),
                Map.of("opened", "{\"content\":\"<owner>\"}", "closed", "{}"));
        WebhookDispatcher dispatcher = new WebhookDispatcher(new AtomicReference<>(both), this.sender);

        Assertions.assertEquals(0, dispatcher.dispatch("opened", false, Map.of("owner", "Steve")));
        Assertions.assertEquals(1, dispatcher.dispatch("opened", true, Map.of("owner", "Steve")));
        Assertions.assertEquals(0, dispatcher.dispatch("claimed", true, Map.of()));

        for (int attempt = 0; attempt < 100 && this.received.isEmpty(); attempt++) {
            Thread.sleep(20);
        }
        Assertions.assertEquals(List.of("{\"content\":\"Steve\"}"), this.received);
    }

    @Test
    void anEmptyUrlSendsNothing() {
        WebhookSettings off = new WebhookSettings(List.of(new Webhook("log", Optional.empty(), Set.of("opened"))),
                Map.of("opened", "{}"));

        Assertions.assertEquals(0, new WebhookDispatcher(new AtomicReference<>(off), this.sender)
                .dispatch("opened", true, Map.of()));
    }

    @Test
    void theManifestUsesKebabCaseKeysAndTheHostClass() {
        ModuleManifests.assertValid(WebhooksTest.class, "webhooks", WebhooksModule.class, true);
    }
}
