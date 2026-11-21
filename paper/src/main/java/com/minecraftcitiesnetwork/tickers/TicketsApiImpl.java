package com.minecraftcitiesnetwork.tickers;

import com.minecraftcitiesnetwork.tickers.api.ChatReturnApi;
import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.api.ProfileView;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import com.minecraftcitiesnetwork.tickers.api.TranscriptWriter;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.name.SwappableNameResolver;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.shop.PointsService;
import com.minecraftcitiesnetwork.tickers.stats.StaffStats;
import com.minecraftcitiesnetwork.tickers.stats.StatsService;
import com.minecraftcitiesnetwork.tickers.storage.ChatReturnStore;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** The api other plugins and the feature modules see. It only reads, apart from chat records. */
public final class TicketsApiImpl implements TicketsApi {

    private final String serverId;
    private final TicketRepository repository;
    private final ProfileStore profiles;
    private final Presence presence;
    private final SwappableNameResolver names;
    private final TranscriptService transcripts;
    private final ChatReturnStore chatReturns;
    private final StatsService stats;
    private final PointsService points;
    private final BooleanSupplier shopEnabled;
    private final Predicate<UUID> onDuty;
    private final AtomicReference<TicketSettings> settings;
    private final Clock clock;
    private final Executor dbExecutor;
    private final Logger logger;
    /** The presence entry of every player on this server. Main thread only. */
    private final Supplier<Map<UUID, PresenceEntry>> localPresence;

    public TicketsApiImpl(@NotNull String serverId, @NotNull TicketRepository repository,
                          @NotNull ProfileStore profiles, @NotNull Presence presence,
                          @NotNull SwappableNameResolver names, @NotNull TranscriptService transcripts,
                          @NotNull ChatReturnStore chatReturns, @NotNull StatsService stats,
                          @NotNull PointsService points, @NotNull BooleanSupplier shopEnabled,
                          @NotNull Predicate<UUID> onDuty, @NotNull AtomicReference<TicketSettings> settings,
                          @NotNull Clock clock, @NotNull Executor dbExecutor, @NotNull Logger logger,
                          @NotNull Supplier<Map<UUID, PresenceEntry>> localPresence) {
        this.serverId = serverId;
        this.repository = repository;
        this.profiles = profiles;
        this.presence = presence;
        this.names = names;
        this.transcripts = transcripts;
        this.chatReturns = chatReturns;
        this.stats = stats;
        this.points = points;
        this.shopEnabled = shopEnabled;
        this.onDuty = onDuty;
        this.settings = settings;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
        this.localPresence = localPresence;
    }

    @Override
    public @NotNull String serverId() {
        return this.serverId;
    }

    @Override
    public @NotNull CompletableFuture<Optional<Ticket>> ticket(long id) {
        return async("read a ticket", () -> this.repository.byId(id));
    }

    @Override
    public @NotNull CompletableFuture<List<Ticket>> openTicketsOf(@NotNull UUID player) {
        return async("read a player's tickets", () -> this.repository.openTicketsOf(player));
    }

    @Override
    public @NotNull CompletableFuture<Optional<TicketMembers>> membersOf(@NotNull UUID player) {
        return async("read a ticket's members", () -> this.repository.ledBy(player)
                .or(() -> this.repository.helpingOn(player).stream().findFirst())
                .or(() -> this.repository.openTicketsOf(player).stream().filter(TicketsApiImpl::handled).findFirst())
                .flatMap(this::members));
    }

    @Override
    public @NotNull CompletableFuture<Optional<TicketMembers>> membersOfTicket(long ticketId) {
        return async("read a ticket's members", () -> this.repository.byId(ticketId)
                .filter(TicketsApiImpl::handled).flatMap(this::members));
    }

    private static boolean handled(@NotNull Ticket ticket) {
        return ticket.stage() == TicketStage.IN_PROGRESS || ticket.stage() == TicketStage.ON_HOLD;
    }

    private @NotNull Optional<TicketMembers> members(@NotNull Ticket ticket) {
        return ticket.lead().map(lead -> new TicketMembers(ticket.id(), ticket.owner(), lead,
                Set.copyOf(this.repository.helpersOf(ticket.id()))));
    }

    @Override
    public @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player) {
        return async("read a profile", () -> this.profiles.byUuids(List.of(player)).stream().findFirst()
                .map(TicketsApiImpl::view));
    }

    @Override
    public @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastOn(@NotNull String server,
                                                                           @NotNull Optional<String> tier) {
        return async("find offline staff", () -> {
            List<Profile> staff = this.profiles.staffLastOn(server).stream()
                    .filter(profile -> tier.isEmpty() || tier.equals(profile.tier()))
                    .filter(profile -> this.onDuty.test(profile.uuid())).toList();
            // Staff who are online anywhere are told by the server they are on.
            Set<UUID> present = this.presence.ofAll(staff.stream().map(Profile::uuid).toList()).keySet();
            return staff.stream().filter(profile -> !present.contains(profile.uuid())).map(TicketsApiImpl::view)
                    .toList();
        });
    }

    private static @NotNull ProfileView view(@NotNull Profile profile) {
        return new ProfileView(profile.uuid(), profile.name(), profile.lastServer(), profile.staff(), profile.tier());
    }

    @Override
    public @NotNull CompletableFuture<Optional<String>> serverOf(@NotNull UUID player) {
        return async("find a player's server", () -> this.presence.of(player).map(PresenceEntry::server));
    }

    @Override
    public @NotNull Set<UUID> onlineStaffHere(@NotNull Optional<String> tier) {
        Set<UUID> staff = new HashSet<>();
        this.localPresence.get().forEach((player, entry) -> {
            if (entry.staff() && entry.onDuty() && (tier.isEmpty() || tier.equals(entry.tier()))) {
                staff.add(player);
            }
        });
        return staff;
    }

    @Override
    public boolean isOnDuty(@NotNull UUID staff) {
        return this.onDuty.test(staff);
    }

    @Override
    public @NotNull TranscriptWriter transcriptWriter() {
        return this.transcripts;
    }

    @Override
    public @NotNull ChatReturnApi chatReturn() {
        return new ChatReturnApi() {
            @Override
            public @NotNull CompletableFuture<Void> save(@NotNull UUID player, @NotNull String channel) {
                return async("save a chat channel", () -> {
                    TicketsApiImpl.this.chatReturns.saveIfAbsent(player, channel);
                    return null;
                });
            }

            @Override
            public @NotNull CompletableFuture<Optional<String>> take(@NotNull UUID player) {
                return async("read a saved chat channel", () -> TicketsApiImpl.this.chatReturns.take(player));
            }
        };
    }

    @Override
    public @NotNull NameResolverApi names() {
        return this.names;
    }

    @Override
    public @NotNull NameResolverApi replaceNames(@NotNull NameResolverApi resolver) {
        return this.names.replace(resolver);
    }

    @Override
    public @NotNull CompletableFuture<QueueCounts> queueCounts() {
        return async("count tickets", () -> {
            ZoneId zone = this.settings.get().zone();
            Instant startOfToday = this.clock.instant().atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
            return new QueueCounts(this.repository.countIn(TicketStage.WAITING),
                    this.repository.countIn(TicketStage.IN_PROGRESS) + this.repository.countIn(TicketStage.ON_HOLD),
                    this.repository.finishedSince(startOfToday), this.repository.finishedAllTime());
        });
    }

    @Override
    public @NotNull CompletableFuture<StaffNumbers> staffNumbers(@NotNull UUID staff) {
        CompletableFuture<StaffStats> counted = this.stats.staffStats(staff);
        if (!this.shopEnabled.getAsBoolean()) {
            return counted.thenApply(own -> new StaffNumbers(own.resolved(), own.rejected(), OptionalLong.empty()));
        }
        return counted.thenCombine(this.points.balance(staff),
                (own, balance) -> new StaffNumbers(own.resolved(), own.rejected(), OptionalLong.of(balance)));
    }

    @Override
    public @NotNull CompletableFuture<List<LeaderboardEntry>> leaderboard(int count) {
        return this.stats.leaderboard(count).thenCompose(board -> this.names
                .namesOf(board.stream().map(StaffStats::staff).toList())
                .thenApply(resolved -> board.stream().map(entry -> new LeaderboardEntry(entry.staff(),
                        Names.display(entry.staff(), resolved), entry.total())).toList()));
    }

    private <T> @NotNull CompletableFuture<T> async(@NotNull String what, @NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.dbExecutor).whenComplete((result, thrown) -> {
            if (thrown != null) {
                Throwable cause = thrown instanceof CompletionException && thrown.getCause() != null
                        ? thrown.getCause() : thrown;
                this.logger.log(Level.SEVERE, "Could not " + what + ".", cause);
            }
        });
    }
}
