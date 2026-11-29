package com.minecraftcitiesnetwork.tickers;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLifecycleManager;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLoader;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import com.minecraftcitiesnetwork.tickers.collab.CollaborationService;
import com.minecraftcitiesnetwork.tickers.collab.MentorService;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.command.StatsReplies;
import com.minecraftcitiesnetwork.tickers.command.TicketCommand;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import com.minecraftcitiesnetwork.tickers.config.DatabaseSettings;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.dialog.CollabDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.DialogRenderer;
import com.minecraftcitiesnetwork.tickers.dialog.EscalateBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.HelpMenuBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.HelpMenuDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.HistoryDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.MentorBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.MentorDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.QueueDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.QueuePageBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.RejectBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.ShopBuilder;
import com.minecraftcitiesnetwork.tickers.dialog.ShopDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.TicketFormBuilder;
import com.minecraftcitiesnetwork.tickers.duty.DutyCache;
import com.minecraftcitiesnetwork.tickers.duty.DutyService;
import com.minecraftcitiesnetwork.tickers.message.Messages;
import com.minecraftcitiesnetwork.tickers.name.ProfileNameResolver;
import com.minecraftcitiesnetwork.tickers.name.SwappableNameResolver;
import com.minecraftcitiesnetwork.tickers.network.AwayTracker;
import com.minecraftcitiesnetwork.tickers.network.BukkitLocalPlayers;
import com.minecraftcitiesnetwork.tickers.network.EventDelivery;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.network.RedisArrivals;
import com.minecraftcitiesnetwork.tickers.network.RedisConnection;
import com.minecraftcitiesnetwork.tickers.network.RedisEventBus;
import com.minecraftcitiesnetwork.tickers.network.RedisPresence;
import com.minecraftcitiesnetwork.tickers.player.ArrivalListener;
import com.minecraftcitiesnetwork.tickers.player.BukkitMoveTarget;
import com.minecraftcitiesnetwork.tickers.player.BukkitPlayerState;
import com.minecraftcitiesnetwork.tickers.player.DutyDelivery;
import com.minecraftcitiesnetwork.tickers.player.EventEffects;
import com.minecraftcitiesnetwork.tickers.player.Handling;
import com.minecraftcitiesnetwork.tickers.player.Mover;
import com.minecraftcitiesnetwork.tickers.player.PresenceWriter;
import com.minecraftcitiesnetwork.tickers.player.ProfileListener;
import com.minecraftcitiesnetwork.tickers.player.ReturnService;
import com.minecraftcitiesnetwork.tickers.player.StaffEffects;
import com.minecraftcitiesnetwork.tickers.player.TierResolver;
import com.minecraftcitiesnetwork.tickers.shop.PointsService;
import com.minecraftcitiesnetwork.tickers.stats.StatsService;
import com.minecraftcitiesnetwork.tickers.storage.ChatReturnStore;
import com.minecraftcitiesnetwork.tickers.storage.DutyStore;
import com.minecraftcitiesnetwork.tickers.storage.MariaDatabase;
import com.minecraftcitiesnetwork.tickers.storage.MentorStore;
import com.minecraftcitiesnetwork.tickers.storage.PointsStore;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import com.minecraftcitiesnetwork.tickers.storage.ReturnPointStore;
import com.minecraftcitiesnetwork.tickers.storage.StatsStore;
import com.minecraftcitiesnetwork.tickers.storage.SweepStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.storage.TranscriptStore;
import com.minecraftcitiesnetwork.tickers.sweep.NetworkSweeper;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.TicketDetails;
import com.minecraftcitiesnetwork.tickers.ticket.TicketService;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptService;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class TickersPlugin extends JavaPlugin {

    private static final int DB_THREADS = 4;
    /**
     * How often who is off duty is read from the database again: every minute. Duty messages keep
     * every server current between reads, but one is missed while Redis is down.
     */
    private static final long DUTY_RELOAD_TICKS = 1200;
    /**
     * How often everyone on this server is written as present again: every 5 seconds. It is what
     * puts right a presence write that was lost or arrived late, so it must stay well inside the
     * shortest sensible {@code away-debounce-seconds}, or one lost write puts a ticket on hold.
     */
    private static final long HEARTBEAT_TICKS = 100;
    /** How often tickets are checked for holds, reminders and requeues: every 5 seconds. */
    private static final long SWEEP_TICKS = 100;
    private static final int SHUTDOWN_SECONDS = 30;

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>();
    private final AtomicReference<HelpMenuSettings> menu = new AtomicReference<>();
    private final AtomicReference<ShopSettings> shop = new AtomicReference<>();
    private final AtomicReference<TierSettings> tiers = new AtomicReference<>();

    private @Nullable ExecutorState executors;
    private @Nullable MariaDatabase database;
    private @Nullable RedisConnection redis;
    private @Nullable PresenceWriter presenceWriter;
    private @Nullable StaffEffects staffEffects;
    private @Nullable ModuleLifecycleManager<TickersPlugin> modules;
    private @Nullable TicketsApi api;

    @Override
    public void onEnable() {
        Function<String, InputStream> bundled = this::getResource;
        ConfigFiles files = new ConfigFiles(getDataFolder().toPath(), bundled, getLogger());
        Messages messages = new Messages(files);
        NetworkSettings network;
        DatabaseSettings databaseSettings;
        try {
            network = files.load("network", NetworkSettings.class);
            databaseSettings = files.load("database", DatabaseSettings.class);
            this.settings.set(files.load("settings", TicketSettings.class));
            this.menu.set(HelpMenuSettings.read(files.load("help-menu")));
            this.shop.set(ShopSettings.read(files.load("shop")));
            this.tiers.set(TierSettings.read(files.load("tiers")));
            messages.reload(bundled);
        } catch (IOException | RuntimeException ex) {
            disable("Could not load the settings; disabling.", ex);
            return;
        }

        ExecutorState executorState = createExecutors();
        this.executors = executorState;
        Executor mainThread = executorState.mainThreadExec();
        ExecutorService dbExec = executorState.dbExec();

        MariaDatabase mariaDatabase;
        try {
            mariaDatabase = new MariaDatabase(databaseSettings, getLogger());
            this.database = mariaDatabase;
            mariaDatabase.migrate();
        } catch (SQLException | RuntimeException ex) {
            disable("Could not reach or migrate the database; disabling. Check database.yml.", ex);
            return;
        }

        // Redis is optional at runtime: an unreachable Redis is reported by the connection itself.
        RedisConnection redisConnection = new RedisConnection(network, executorState.redisExec(), getLogger());
        this.redis = redisConnection;
        RedisPresence redisPresence = new RedisPresence(redisConnection, RedisPresence.DEFAULT_TTL_SECONDS);
        PresenceWriter presenceWriter = new PresenceWriter(redisPresence, network.serverId(),
                executorState.presenceExec(), getLogger());
        this.presenceWriter = presenceWriter;
        RedisEventBus bus = new RedisEventBus(redisConnection, network.serverId(), getLogger());

        Clock clock = Clock.systemUTC();
        TicketTypes types = new TicketTypes(new DescriptionRules(this.settings));
        TicketRepository repository = new TicketRepository(mariaDatabase);
        ProfileStore profiles = new ProfileStore(mariaDatabase);
        SwappableNameResolver names = new SwappableNameResolver(new ProfileNameResolver(profiles, dbExec,
                getLogger()));
        TicketTransitions transitions = new TicketTransitions(mariaDatabase, clock, this.settings, this.shop);
        TicketService service = new TicketService(transitions, repository, names, redisPresence, bus,
                this.settings, network.serverId(), clock, dbExec, getLogger());
        DutyStore dutyStore = new DutyStore(mariaDatabase);
        DutyCache dutyCache = new DutyCache(clock);
        DutyService duty = new DutyService(dutyStore, repository, dutyCache, bus, network.serverId(), clock, dbExec,
                getLogger());
        CollaborationService collab = new CollaborationService(transitions, repository, redisPresence, bus,
                dutyCache::isOnDuty, this.tiers, network.serverId(), dbExec, getLogger());
        MentorService mentors = new MentorService(new MentorStore(mariaDatabase), clock, dbExec, getLogger());
        // First, so the cache is current before anything else hears of a duty change.
        bus.subscribeDuty(dutyCache::apply);
        duty.reload();
        getServer().getScheduler().runTaskTimer(this, duty::reload, DUTY_RELOAD_TICKS, DUTY_RELOAD_TICKS);
        TicketDetails details = new TicketDetails(repository, types, dbExec, getLogger());
        TicketReplies replies = new TicketReplies(messages.container(), this.settings, this.menu);
        StaffEffects effects = new StaffEffects(this.settings, messages.container());
        this.staffEffects = effects;
        BukkitMoveTarget moveTarget = new BukkitMoveTarget(getServer(), network.serverId());
        RedisArrivals arrivals = new RedisArrivals(redisConnection, RedisArrivals.DEFAULT_TTL_SECONDS);
        ReturnPointStore returnPoints = new ReturnPointStore(mariaDatabase);
        Mover mover = new Mover(redisPresence, arrivals, returnPoints, network, moveTarget, clock, dbExec, mainThread,
                getLogger());
        ReturnService returns = new ReturnService(arrivals, returnPoints, network, moveTarget, dbExec, mainThread,
                getLogger());
        Handling handling = new Handling(effects, mover, returns, names, replies, this.settings, mainThread,
                getLogger());
        // A tick later: a player who has only just joined cannot be teleported yet.
        getServer().getPluginManager().registerEvents(new ArrivalListener(arrivals, moveTarget, network.serverId(),
                collab::isHandling, returnPoints::isStill, returnPoints::clearIfStill, dbExec,
                task -> getServer().getScheduler().runTaskLater(this, task, 1L), getLogger()), this);

        // What an event says is checked against the database before a staff member's effects change.
        EventEffects eventEffects = handling.eventEffects(collab::handling, getServer());
        EventDelivery delivery = new EventDelivery(new BukkitLocalPlayers(getServer()), messages.container(), names,
                this.settings, category -> this.menu.get().categoryLabel(category),
                getServer().getPluginManager()::callEvent, network.serverId(), mainThread, clock,
                eventEffects::ended, dutyCache::isOnDuty, eventEffects::started,
                tier -> this.tiers.get().tier(tier)
                        .map(known -> MiniMessage.miniMessage().deserialize(known.name()))
                        .orElseGet(() -> Component.text(tier)),
                getLogger());
        bus.subscribe(delivery::deliver);
        BukkitLocalPlayers localPlayers = new BukkitLocalPlayers(getServer());
        bus.subscribeDuty(new DutyDelivery(localPlayers, messages.container(), staff -> {
            PresenceEntry entry = localPresence(network.serverId(), dutyCache).get(staff);
            if (entry != null) {
                presenceWriter.refresh(Map.of(staff, entry));
            }
        }, clock, mainThread)::deliver);
        bus.start();

        HelpMenuBuilder menuBuilder = new HelpMenuBuilder(types);
        menuBuilder.problems(this.menu.get()).forEach(getLogger()::warning);
        DialogRenderer renderer = new DialogRenderer(messages.container());
        HelpMenuDialogs menus = new HelpMenuDialogs(renderer, menuBuilder, new TicketFormBuilder(messages.container()),
                types, service, names, replies, this.menu, this.settings, mainThread, getLogger());
        QueueDialogs queues = new QueueDialogs(renderer, new QueuePageBuilder(messages.container()),
                new RejectBuilder(messages.container()), service, details, names, replies, handling,
                messages.container(), this.menu, this.settings, mainThread, getLogger());

        ProfileListener profileListener = new ProfileListener(profiles::upsert, presenceWriter,
                service::waitingCount, eventEffects, effects, messages.container(), this.settings,
                network.serverId(), clock, dbExec, mainThread, dutyCache::isOnDuty, this.tiers, getLogger());
        getServer().getPluginManager().registerEvents(profileListener, this);
        // Nobody is online on a normal start. See onDisable, which took their effects away.
        profileListener.alreadyOnline(getServer().getOnlinePlayers());
        // The heartbeat: on the main thread, where the players are read.
        getServer().getScheduler().runTaskTimer(this,
                () -> presenceWriter.refresh(localPresence(network.serverId(), dutyCache)),
                HEARTBEAT_TICKS, HEARTBEAT_TICKS);
        // Every server sweeps. Each change is conditional, so only one of them makes it.
        NetworkSweeper sweeper = new NetworkSweeper(transitions, new SweepStore(mariaDatabase), dutyStore,
                redisPresence, new AwayTracker(redisConnection), bus, this.settings, network.serverId(), clock,
                getLogger());
        getServer().getScheduler().runTaskTimer(this, () -> sweeper.sweepOn(dbExec), SWEEP_TICKS, SWEEP_TICKS);

        StatsService statsService = new StatsService(new StatsStore(mariaDatabase), this.settings, clock, dbExec,
                getLogger());
        PointsService pointsService = new PointsService(new PointsStore(mariaDatabase), this.shop, clock, dbExec,
                getLogger());
        StatsReplies statsReplies = new StatsReplies(messages.container(), this.settings, this.menu);
        ShopDialogs shopDialogs = new ShopDialogs(renderer, new ShopBuilder(messages.container()), pointsService,
                statsReplies, this.shop, mainThread, getLogger());
        TranscriptService transcripts = new TranscriptService(new TranscriptStore(mariaDatabase), this.settings,
                dbExec, getLogger());
        TicketsApiImpl ticketsApi = new TicketsApiImpl(network.serverId(), repository, profiles, redisPresence, names,
                transcripts, new ChatReturnStore(mariaDatabase), statsService, pointsService,
                () -> this.shop.get().enabled(), dutyCache::isOnDuty, this.settings, clock, dbExec, getLogger(),
                () -> localPresence(network.serverId(), dutyCache));
        this.api = ticketsApi;
        getServer().getServicesManager().register(TicketsApi.class, ticketsApi, this, ServicePriority.Normal);
        HistoryDialogs historyDialogs = new HistoryDialogs(renderer, statsService, details, names, statsReplies,
                replies, transcripts, mainThread, getLogger());

        LoggedTasks reloads = new LoggedTasks(dbExec, getLogger());
        Reloader reloader = new Reloader(files, messages, this.settings, this.menu, this.shop, this.tiers,
                bundled, getLogger());
        TicketCommand.Dependencies commandDependencies = new TicketCommand.Dependencies(service, details, replies,
                menus, queues, handling, names,
                () -> reloads.supply("reload the settings", () -> {
                    boolean loaded = reloader.reload();
                    if (loaded) {
                        menuBuilder.problems(this.menu.get()).forEach(getLogger()::warning);
                        // The shop commands appear and disappear with the shop, so players' command
                        // lists are sent again.
                        mainThread.execute(() -> {
                            getServer().getOnlinePlayers().forEach(Player::updateCommands);
                            reloadModules();
                        });
                    }
                    return loaded;
                }),
                getPluginMeta().getVersion(), String.join(", ", getPluginMeta().getAuthors()), mainThread,
                statsService, pointsService, statsReplies, shopDialogs, historyDialogs,
                () -> this.shop.get().enabled(), duty, collab, mentors,
                new CollabDialogs(renderer, new EscalateBuilder(messages.container()), collab, names, replies,
                        eventEffects, this.tiers, mainThread, getLogger()), transcripts,
                new MentorDialogs(renderer, new MentorBuilder(messages.container()), mentors, names, replies,
                        mainThread, getLogger()), getLogger(), eventEffects);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                TicketCommand.create(commandDependencies), TicketCommand.DESCRIPTION, List.of(TicketCommand.ALIAS)));

        // Last: feature modules depend on the plugin being fully up.
        startModules();
    }

    /**
     * What feature modules may ask of the plugin.
     *
     * @throws IllegalStateException if the plugin did not finish enabling
     */
    public @NotNull TicketsApi api() {
        TicketsApi current = this.api;
        if (current == null) {
            throw new IllegalStateException("Tickers is not enabled.");
        }
        return current;
    }

    @Override
    public void onDisable() {
        StaffEffects effects = this.staffEffects;
        if (effects != null) {
            // First, and with no IO. A server that stops kicks its players after its plugins are
            // disabled, so no quit event reaches the plugin: this is what a quit would have done.
            // If the server keeps running, onEnable gives them back (ProfileListener.alreadyOnline).
            effects.leavingAll(getServer().getOnlinePlayers().stream().map(BukkitPlayerState::new).toList(),
                    getLogger());
        }
        if (this.modules != null) {
            // First: modules may still use everything below.
            this.modules.stop();
        }
        getServer().getScheduler().cancelTasks(this);
        PresenceWriter currentWriter = this.presenceWriter;
        if (currentWriter != null) {
            // So nobody on this server reads as online after it stops.
            currentWriter.close(getServer().getOnlinePlayers().stream().map(Player::getUniqueId).toList());
        }
        if (this.redis != null) {
            this.redis.close();
        }
        ExecutorState state = this.executors;
        if (state != null) {
            shutDown(state.presenceExec(), "presence");
            shutDown(state.dbExec(), "database");
            shutDown(state.redisExec(), "Redis");
        }
        if (this.database != null) {
            this.database.close();
        }
    }

    /** The presence entry of every player on this server. Main thread only. */
    private @NotNull Map<UUID, PresenceEntry> localPresence(@NotNull String serverId, @NotNull DutyCache duty) {
        Map<UUID, PresenceEntry> entries = new HashMap<>();
        for (Player player : getServer().getOnlinePlayers()) {
            boolean staff = player.hasPermission(Permissions.STAFF);
            Optional<String> tier = staff
                    ? TierResolver.tierOf(this.tiers.get(), player::hasPermission).map(Tier::id) : Optional.empty();
            entries.put(player.getUniqueId(), new PresenceEntry(serverId, staff, tier,
                    !staff || duty.isOnDuty(player.getUniqueId())));
        }
        return entries;
    }

    private @NotNull ExecutorState createExecutors() {
        ClassLoader pluginClassLoader = getClass().getClassLoader();
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "Tickers");
            thread.setDaemon(true);
            thread.setContextClassLoader(pluginClassLoader);
            // A backstop: work given straight to a pool must still fail into the plugin's log, not stderr.
            thread.setUncaughtExceptionHandler((failed, thrown) ->
                    getLogger().log(Level.SEVERE, "A background task failed.", thrown));
            return thread;
        };
        return new ExecutorState(getServer().getScheduler().getMainThreadExecutor(this),
                Executors.newFixedThreadPool(DB_THREADS, threadFactory),
                Executors.newSingleThreadExecutor(threadFactory),
                Executors.newSingleThreadExecutor(threadFactory));
    }

    /** Has every module that can re-read its own config do so. Main thread only: the manager is not thread-safe. */
    private void reloadModules() {
        ModuleLifecycleManager<TickersPlugin> manager = this.modules;
        if (manager == null) {
            return;
        }
        manager.getActiveModules().forEach((name, loaded) -> {
            if (loaded.manifest().reloadable()) {
                manager.reloadAsync(name).exceptionally(thrown -> {
                    // The module keeps its previous config; the rest of the reload stands.
                    getLogger().warning("The " + name + " module kept its previous config: "
                            + LoggedTasks.cause(thrown).getMessage());
                    return null;
                });
            }
        });
    }

    private void startModules() {
        try {
            Path moduleDir = getDataFolder().toPath().resolve("modules");
            Files.createDirectories(moduleDir);
            this.modules = new ModuleLifecycleManager<>(this, new ModuleLoader(moduleDir));
            this.modules.start();
        } catch (IOException | LinkageError ex) {
            // One bad module jar must not stop the plugin enabling.
            getLogger().log(Level.SEVERE, "Could not load feature modules.", ex);
        }
    }

    private void shutDown(@NotNull ExecutorService pool, @NotNull String name) {
        pool.shutdownNow();
        try {
            if (!pool.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
                getLogger().severe("The " + name + " pool did not shut down in time.");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            getLogger().log(Level.SEVERE, "Interrupted while shutting the " + name + " pool down.", ex);
        }
    }

    private void disable(@NotNull String message, @NotNull Throwable cause) {
        getLogger().log(Level.SEVERE, message, cause);
        getServer().getPluginManager().disablePlugin(this);
    }
}
