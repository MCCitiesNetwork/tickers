package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.pluginInfrastructure.util.DurationParserUtil;
import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import com.minecraftcitiesnetwork.tickers.network.EventBus;
import com.minecraftcitiesnetwork.tickers.storage.DutyStore;
import com.minecraftcitiesnetwork.tickers.storage.TicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Staff going off duty and coming back. Off-duty staff get no ticket alerts and do not count as
 * staff being online. The database decides; every server is told of each change so its
 * {@link DutyCache} stays current.
 *
 * <p>A returned future fails only for a broken database or similar; the cause is already logged.
 */
public final class DutyService {

    private final DutyStore store;
    private final TicketRepository repository;
    private final DutyCache cache;
    private final EventBus bus;
    private final String serverId;
    private final Clock clock;
    private final Executor dbExecutor;
    private final Logger logger;

    public DutyService(@NotNull DutyStore store, @NotNull TicketRepository repository, @NotNull DutyCache cache,
                       @NotNull EventBus bus, @NotNull String serverId, @NotNull Clock clock,
                       @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.store = store;
        this.repository = repository;
        this.cache = cache;
        this.bus = bus;
        this.serverId = serverId;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
    }

    /** Fills the cache from the database. Call once when the server starts. */
    public @NotNull CompletableFuture<Void> load() {
        return async("load who is off duty", () -> {
            this.cache.load(this.store.all());
            return null;
        });
    }

    /**
     * Takes a staff member off duty for a duration such as {@code 30m} or {@code 1h30m}. Refused
     * while they are leading a ticket.
     *
     * @param byOther whether someone else is doing this to them, so they need telling
     */
    public @NotNull CompletableFuture<DutyResult> goOff(@NotNull UUID staff, @NotNull String durationInput,
                                                        boolean byOther) {
        Duration duration;
        try {
            duration = DurationParserUtil.parse(durationInput);
        } catch (IllegalArgumentException ex) {
            return CompletableFuture.completedFuture(new DutyResult.InvalidDuration(durationInput));
        }
        return async("take a staff member off duty", () -> {
            if (this.repository.ledBy(staff).isPresent()) {
                return new DutyResult.StillLeading();
            }
            Instant until = this.clock.instant().truncatedTo(ChronoUnit.SECONDS).plus(duration);
            this.store.goOff(staff, until);
            this.bus.publishDuty(new DutyMessage(this.serverId, staff, Optional.of(until),
                    byOther ? DutyMessage.Cause.OTHER : DutyMessage.Cause.SELF));
            return new DutyResult.OffDuty(duration, until);
        });
    }

    /** Puts a staff member back on duty before their time is up. */
    public @NotNull CompletableFuture<DutyResult> goOn(@NotNull UUID staff) {
        return async("put a staff member back on duty", () -> {
            // Only the call that removed the row announces it, so two servers cannot both.
            if (!this.store.goOn(staff)) {
                return new DutyResult.AlreadyOnDuty();
            }
            this.bus.publishDuty(new DutyMessage(this.serverId, staff, Optional.empty(), DutyMessage.Cause.SELF));
            return new DutyResult.OnDuty();
        });
    }

    /** Everyone off duty, soonest back first. */
    public @NotNull CompletableFuture<List<StaffDutyEntry>> list() {
        return async("list who is off duty", () -> this.store.all().entrySet().stream()
                .map(entry -> new StaffDutyEntry(entry.getKey(), entry.getValue())).toList());
    }

    /** From this server's cache, so it is safe on the main thread. */
    public boolean isOnDuty(@NotNull UUID staff) {
        return this.cache.isOnDuty(staff);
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
