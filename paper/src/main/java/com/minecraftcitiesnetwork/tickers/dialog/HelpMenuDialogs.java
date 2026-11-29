package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.MenuAction;
import com.minecraftcitiesnetwork.tickers.config.MenuButton;
import com.minecraftcitiesnetwork.tickers.config.MenuCategory;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.ticket.TicketService;
import com.minecraftcitiesnetwork.tickers.type.HelpType;
import com.minecraftcitiesnetwork.tickers.type.OpenRequest;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import com.minecraftcitiesnetwork.tickers.type.TypeField;
import com.minecraftcitiesnetwork.tickers.type.Validation;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The help menu and the ticket forms it leads to: the only way a ticket is opened. Server-only;
 * what the dialogs contain is decided by the tested builders, and what a submission means by the
 * ticket types and the service.
 */
public final class HelpMenuDialogs {

    private final DialogRenderer renderer;
    private final HelpMenuBuilder menuBuilder;
    private final TicketFormBuilder formBuilder;
    private final TicketTypes types;
    private final TicketService service;
    private final NameResolver names;
    private final TicketReplies replies;
    private final AtomicReference<HelpMenuSettings> menu;
    private final AtomicReference<TicketSettings> settings;
    private final Executor mainThread;
    private final Logger logger;

    public HelpMenuDialogs(@NotNull DialogRenderer renderer, @NotNull HelpMenuBuilder menuBuilder,
                           @NotNull TicketFormBuilder formBuilder, @NotNull TicketTypes types,
                           @NotNull TicketService service, @NotNull NameResolver names, @NotNull TicketReplies replies,
                           @NotNull AtomicReference<HelpMenuSettings> menu,
                           @NotNull AtomicReference<TicketSettings> settings, @NotNull Executor mainThread,
                           @NotNull Logger logger) {
        this.renderer = renderer;
        this.menuBuilder = menuBuilder;
        this.formBuilder = formBuilder;
        this.types = types;
        this.service = service;
        this.names = names;
        this.replies = replies;
        this.menu = menu;
        this.settings = settings;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    public void openMenu(@NotNull Player player) {
        HelpMenuModel model = this.menuBuilder.build(this.menu.get(), this.settings.get(), player::hasPermission);
        player.showDialog(this.renderer.helpMenu(model, this::clicked));
    }

    /** Opens a ticket type's form directly, as /ticket report does. */
    public void openForm(@NotNull Player player, @NotNull String typeId, @NotNull String category) {
        showForm(player, typeId, category, Map.of());
    }

    private void clicked(@NotNull Player player, @NotNull MenuButton button, @NotNull String otherText) {
        for (MenuAction action : button.actions()) {
            switch (action) {
                // The message is the server owner's own template, so parsing it is right.
                case MenuAction.Message message ->
                        player.sendMessage(MiniMessage.miniMessage().deserialize(message.miniMessage()));
                case MenuAction.PlayerCommand command -> player.performCommand(command.command());
                case MenuAction.OpenTicket open ->
                        showForm(player, open.type(), open.category().orElse(open.type()), Map.of());
                case MenuAction.SubmitOther ignored -> submit(player, this.types.help(),
                        HelpMenuSettings.OTHER_CATEGORY, Map.of(HelpType.DESCRIPTION_FIELD, otherText), true);
            }
        }
    }

    private void showForm(@NotNull Player player, @NotNull String typeId, @NotNull String category,
                          @NotNull Map<String, String> typed) {
        Optional<TicketType<?>> type = this.types.byId(typeId);
        if (type.isEmpty() || !player.hasPermission(permissionFor(typeId))) {
            return;
        }
        TicketFormModel model = this.formBuilder.build(type.get(), category, this.menu.get(), this.settings.get(), typed);
        player.showDialog(this.renderer.ticketForm(model,
                (submitter, values) -> submit(submitter, type.get(), category, values, false),
                this::openMenu));
    }

    private static @NotNull String permissionFor(@NotNull String typeId) {
        return ReportType.ID.equals(typeId) ? Permissions.REPORT : Permissions.OPEN;
    }

    /**
     * Resolves the player fields, lets the type validate, and opens the ticket.
     *
     * @param fromMenu true when the text came from the menu's own box, so a refusal reopens the
     *                 menu's form for that type with what was typed
     */
    private <D> void submit(@NotNull Player player, @NotNull TicketType<D> type, @NotNull String category,
                            @NotNull Map<String, String> typed, boolean fromMenu) {
        if (!player.hasPermission(permissionFor(type.id()))) {
            return;
        }
        boolean descriptionRequired = this.menu.get().category(category).map(MenuCategory::descriptionRequired)
                .orElse(false) || fromMenu;
        UUID owner = player.getUniqueId();
        String ownerName = player.getName();
        resolvePlayers(player, type, descriptionRequired, typed).thenAcceptAsync(resolved -> {
            if (resolved.isEmpty()) {
                // A message has already said which name was not found.
                showForm(player, type.id(), category, typed);
                return;
            }
            OpenRequest request = new OpenRequest(owner, category, descriptionRequired, typed, resolved.get());
            switch (type.validate(request)) {
                case Validation.Invalid<D> invalid -> {
                    player.sendMessage(this.replies.invalid(invalid.messageKey()));
                    showForm(player, type.id(), category, typed);
                }
                case Validation.Valid<D> valid -> this.service
                        .open(type, valid.details(), valid.description(), owner, category, ownerName)
                        .thenAcceptAsync(result -> send(player, this.replies.open(result)), this.mainThread)
                        .exceptionally(thrown -> failed(player, thrown));
            }
        }, this.mainThread).exceptionally(thrown -> failed(player, thrown));
    }

    private Void failed(@NotNull Player player, @NotNull Throwable thrown) {
        return DialogFailures.report(this.logger, this.mainThread, player,
                () -> this.replies.message(MessageKeys.COMMON_ERROR), thrown);
    }

    /** The UUID behind each player field; empty when a name is missing or unknown, after telling the player. */
    private @NotNull CompletableFuture<Optional<Map<String, UUID>>> resolvePlayers(
            @NotNull Player player, @NotNull TicketType<?> type, boolean descriptionRequired,
            @NotNull Map<String, String> typed) {
        CompletableFuture<Optional<Map<String, UUID>>> result = CompletableFuture.completedFuture(Optional.of(new HashMap<>()));
        for (TypeField field : type.fields(descriptionRequired)) {
            if (!(field instanceof TypeField.PlayerField)) {
                continue;
            }
            String name = typed.getOrDefault(field.key(), "").trim();
            result = result.thenCompose(soFar -> {
                if (soFar.isEmpty()) {
                    return CompletableFuture.completedFuture(soFar);
                }
                if (name.isEmpty()) {
                    this.mainThread.execute(() -> send(player, this.replies.message(MessageKeys.REPORT_PLAYER_REQUIRED)));
                    return CompletableFuture.completedFuture(Optional.<Map<String, UUID>>empty());
                }
                return this.names.uuidOf(name).thenApply(uuid -> {
                    if (uuid.isEmpty()) {
                        this.mainThread.execute(() -> send(player, this.replies.message(
                                MessageKeys.COMMON_UNKNOWN_PLAYER, MessageContainer.value("name", name))));
                        return Optional.<Map<String, UUID>>empty();
                    }
                    soFar.get().put(field.key(), uuid.get());
                    return soFar;
                });
            });
        }
        return result;
    }

    private static void send(@NotNull Player player, @NotNull Component message) {
        if (player.isOnline()) {
            player.sendMessage(message);
        }
    }
}
