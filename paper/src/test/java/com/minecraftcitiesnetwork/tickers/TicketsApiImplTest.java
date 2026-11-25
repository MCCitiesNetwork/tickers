package com.minecraftcitiesnetwork.tickers;

import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.api.ProfileView;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.name.ProfileNameResolver;
import com.minecraftcitiesnetwork.tickers.name.SwappableNameResolver;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import com.minecraftcitiesnetwork.tickers.shop.PointsService;
import com.minecraftcitiesnetwork.tickers.stats.StatsService;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.ChatReturnStore;
import com.minecraftcitiesnetwork.tickers.storage.PointsStore;
import com.minecraftcitiesnetwork.tickers.storage.Profile;
import com.minecraftcitiesnetwork.tickers.storage.ProfileStore;
import com.minecraftcitiesnetwork.tickers.storage.StatsStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import com.minecraftcitiesnetwork.tickers.storage.TicketTransitions;
import com.minecraftcitiesnetwork.tickers.storage.TranscriptStore;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptService;
import com.minecraftcitiesnetwork.tickers.type.HelpDetails;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TicketsApiImplTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final FakePresence presence = new FakePresence();
    private final Set<UUID> offDuty = new HashSet<>();
    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();
    private final UUID helper = UUID.randomUUID();
    private TicketTransitions transitions;
    private ProfileStore profiles;
    private TicketsApiImpl api;
    private boolean shopOn = true;
    private Map<UUID, PresenceEntry> local = Map.of();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        Logger logger = Logger.getLogger("test");
        this.transitions = new TicketTransitions(database, clock, this.settings,
                new AtomicReference<>(TestShops.shipped()));
        this.profiles = new ProfileStore(database);
        SwappableNameResolver names = new SwappableNameResolver(new ProfileNameResolver(this.profiles, Runnable::run,
                logger));
        this.api = new TicketsApiImpl("lobby", new TicketRepository(database), this.profiles, this.presence, names,
                new TranscriptService(new TranscriptStore(database), this.settings, Runnable::run, logger),
                new ChatReturnStore(database),
                new StatsService(new StatsStore(database), this.settings, clock, Runnable::run, logger),
                new PointsService(new PointsStore(database), new AtomicReference<>(TestShops.shipped()), clock,
                        Runnable::run, logger),
                () -> this.shopOn, staff -> !this.offDuty.contains(staff), this.settings, clock, Runnable::run, logger,
                () -> this.local);
    }

    private long handled() {
        long id = ((OpenResult.Opened) this.transitions.open(new TicketTypes(new DescriptionRules(this.settings)).help(),
                new HelpDetails(), this.owner, "question", "help me", "lobby", 0)).ticket().id();
        this.transitions.claim(id, this.lead);
        this.transitions.joinAsHelper(id, this.helper, true);
        return id;
    }

    private void profile(@NotNull UUID uuid, @NotNull String name, @NotNull String server, boolean staff,
                         @NotNull Optional<String> tier) {
        this.profiles.upsert(new Profile(uuid, name, server, NOW, staff, tier));
    }

    @Test
    void membersOfReturnsTheOwnerLeadAndHelpersOfAnActiveTicketWhicheverOfThemAsks() {
        long id = handled();
        TicketMembers expected = new TicketMembers(id, this.owner, this.lead, Set.of(this.helper));

        Assertions.assertEquals(Optional.of(expected), this.api.membersOf(this.owner).join());
        Assertions.assertEquals(Optional.of(expected), this.api.membersOf(this.lead).join());
        Assertions.assertEquals(Optional.of(expected), this.api.membersOf(this.helper).join());
        Assertions.assertEquals(Optional.of(expected), this.api.membersOfTicket(id).join());
        Assertions.assertEquals(Set.of(this.owner, this.lead, this.helper), expected.all());
        Assertions.assertEquals(Optional.empty(), this.api.membersOf(UUID.randomUUID()).join());
    }

    @Test
    void aWaitingTicketHasNoMembersBecauseNobodyIsHandlingIt() {
        this.transitions.open(new TicketTypes(new DescriptionRules(this.settings)).help(), new HelpDetails(),
                this.owner, "question", "help me", "lobby", 0);

        Assertions.assertEquals(Optional.empty(), this.api.membersOf(this.owner).join());
    }

    @Test
    void aReplacedResolverFallsBackToProfilesWhenItReturnsEmptyOrFails() {
        UUID known = UUID.randomUUID();
        UUID onlyElsewhere = UUID.randomUUID();
        profile(known, "Steve", "lobby", false, Optional.empty());
        NameResolverApi other = new NameResolverApi() {
            @Override
            public @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name) {
                if (name.equals(".Bedrock")) {
                    return CompletableFuture.completedFuture(Optional.of(onlyElsewhere));
                }
                return name.equals("Broken") ? CompletableFuture.failedFuture(new IllegalStateException("down"))
                        : CompletableFuture.completedFuture(Optional.empty());
            }

            @Override
            public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
                Map<UUID, Optional<String>> names = new HashMap<>();
                players.forEach(player -> names.put(player,
                        player.equals(onlyElsewhere) ? Optional.of(".Bedrock") : Optional.empty()));
                return CompletableFuture.completedFuture(names);
            }
        };

        NameResolverApi previous = this.api.replaceNames(other);

        Assertions.assertEquals(Optional.of(onlyElsewhere), this.api.names().uuidOf(".Bedrock").join());
        Assertions.assertEquals(Optional.of(known), this.api.names().uuidOf("Steve").join());
        Assertions.assertEquals(Optional.empty(), this.api.names().uuidOf("Broken").join());
        Assertions.assertEquals(Map.of(known, Optional.of("Steve"), onlyElsewhere, Optional.of(".Bedrock")),
                this.api.names().namesOf(List.of(known, onlyElsewhere)).join());
        // Putting the previous one back undoes it.
        this.api.replaceNames(previous);
        Assertions.assertEquals(Optional.empty(), this.api.names().uuidOf(".Bedrock").join());
    }

    @Test
    void offlineStaffLastOnFiltersByServerTierPresenceAndDuty() {
        UUID here = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        UUID online = UUID.randomUUID();
        UUID away = UUID.randomUUID();
        UUID moderator = UUID.randomUUID();
        profile(here, "A", "lobby", true, Optional.of("helper"));
        profile(elsewhere, "B", "survival", true, Optional.of("helper"));
        profile(online, "C", "lobby", true, Optional.of("helper"));
        profile(away, "D", "lobby", true, Optional.of("helper"));
        profile(moderator, "E", "lobby", true, Optional.of("moderator"));
        profile(UUID.randomUUID(), "F", "lobby", false, Optional.empty());
        this.presence.staffOnline(online, "survival", true);
        this.offDuty.add(away);

        List<UUID> all = this.api.offlineStaffLastOn("lobby", Optional.empty()).join().stream()
                .map(ProfileView::uuid).toList();
        List<UUID> moderators = this.api.offlineStaffLastOn("lobby", Optional.of("moderator")).join().stream()
                .map(ProfileView::uuid).toList();

        Assertions.assertEquals(Set.of(here, moderator), Set.copyOf(all));
        Assertions.assertEquals(List.of(moderator), moderators);
    }

    @Test
    void onlineStaffHereAreOnDutyStaffOfTheTierAndServerOfReadsPresence() {
        UUID helper = UUID.randomUUID();
        UUID moderator = UUID.randomUUID();
        UUID away = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        this.local = Map.of(helper, new PresenceEntry("lobby", true, Optional.of("helper"), true),
                moderator, new PresenceEntry("lobby", true, Optional.of("moderator"), true),
                away, new PresenceEntry("lobby", true, Optional.of("moderator"), false),
                player, new PresenceEntry("lobby", false, Optional.empty(), true));
        this.presence.online(player, "survival");

        Assertions.assertEquals(Set.of(helper, moderator), this.api.onlineStaffHere(Optional.empty()));
        Assertions.assertEquals(Set.of(moderator), this.api.onlineStaffHere(Optional.of("moderator")));
        Assertions.assertEquals(Optional.of("survival"), this.api.serverOf(player).join());
        Assertions.assertEquals(Optional.empty(), this.api.serverOf(helper).join());
    }

    @Test
    void numbersForPlaceholdersComeFromTheSameCountsAsTheCommands() {
        handled();
        this.transitions.close(this.lead);

        Assertions.assertEquals(new QueueCounts(0, 0, 1, 1), this.api.queueCounts().join());
        StaffNumbers numbers = this.api.staffNumbers(this.lead).join();
        Assertions.assertEquals(1, numbers.resolved());
        Assertions.assertEquals(1, numbers.total());
        Assertions.assertTrue(numbers.points().isPresent());
        // The lead and the helper are both credited with one ticket, so they tie and either may be first.
        Assertions.assertEquals(Set.of(this.lead, this.helper), this.api.leaderboard(5).join().stream()
                .map(LeaderboardEntry::staff).collect(Collectors.toSet()));
        this.shopOn = false;
        Assertions.assertEquals(OptionalLong.empty(), this.api.staffNumbers(this.lead).join().points());
    }

    @Test
    void theChannelAPlayerWasInIsSavedOnceAndTakenOnce() {
        UUID player = UUID.randomUUID();

        this.api.chatReturn().save(player, "carbon:global").join();
        this.api.chatReturn().save(player, "tickers:ticket").join();

        Assertions.assertEquals(Optional.of("carbon:global"), this.api.chatReturn().take(player).join());
        Assertions.assertEquals(Optional.empty(), this.api.chatReturn().take(player).join());
    }
}
