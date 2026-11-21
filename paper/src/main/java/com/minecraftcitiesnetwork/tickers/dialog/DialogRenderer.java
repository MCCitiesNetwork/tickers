package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.MenuButton;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns dialog models into Paper dialogs. This is the only class that uses Paper's dialog API,
 * which is experimental: if Paper changes it, the change is contained here.
 *
 * <p>It cannot run under a test, so it is kept free of decisions: what a dialog contains is
 * decided by the model builders, which are tested.
 */
@SuppressWarnings("UnstableApiUsage")
public final class DialogRenderer {

    static final String OTHER_INPUT = "other";
    private static final String REASON_INPUT = "reason";
    private static final String MENTOR_INPUT = "mentor";
    private static final String MENTEE_INPUT = "mentee";
    private static final int PLAYER_NAME_LENGTH = 16;
    private static final int REASON_LENGTH = 200;
    private static final int FORM_WIDTH = 300;
    private static final int ROW_WIDTH = 300;
    private static final int BUTTON_WIDTH = 150;

    /** A dialog's buttons work for ten minutes; a player who leaves one open longer reopens it. */
    private static final ClickCallback.Options CLICK = ClickCallback.Options.builder()
            .uses(ClickCallback.UNLIMITED_USES).lifetime(Duration.ofMinutes(10)).build();

    private final MessageContainer messages;

    public DialogRenderer(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /** What a help-menu button does when clicked; {@code otherText} is the menu's free-text box. */
    @FunctionalInterface
    public interface MenuClick {
        void clicked(@NotNull Player player, @NotNull MenuButton button, @NotNull String otherText);
    }

    public @NotNull Dialog helpMenu(@NotNull HelpMenuModel model, @NotNull MenuClick onClick) {
        // The menu's texts are the server owner's own templates, so parsing them is right.
        MiniMessage mini = MiniMessage.miniMessage();
        List<DialogBody> body = new ArrayList<>();
        for (String line : model.intro()) {
            body.add(DialogBody.plainMessage(mini.deserialize(line), model.width()));
        }
        TextDialogInput other = DialogInput.text(OTHER_INPUT, mini.deserialize(model.otherLabel()))
                .width(model.width())
                .maxLength(model.otherMaxLength())
                .multiline(TextDialogInput.MultilineOptions.create(model.otherMaxLines(), null))
                .build();
        List<ActionButton> buttons = new ArrayList<>();
        for (MenuButton button : model.buttons()) {
            ActionButton.Builder builder = ActionButton.builder(mini.deserialize(button.label())).width(BUTTON_WIDTH)
                    .action(click((player, response) -> onClick.clicked(player, button, text(response, OTHER_INPUT))));
            if (!button.tooltip().isEmpty()) {
                builder.tooltip(mini.deserialize(button.tooltip()));
            }
            buttons.add(builder.build());
        }
        DialogBase base = DialogBase.builder(mini.deserialize(model.title()))
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(body)
                .inputs(List.of(other))
                .build();
        ActionButton close = ActionButton.builder(mini.deserialize(model.closeLabel())).build();
        return dialog(base, DialogType.multiAction(buttons).columns(model.columns()).exitAction(close).build());
    }

    public @NotNull Dialog ticketForm(@NotNull TicketFormModel model,
                                      @NotNull BiConsumer<Player, Map<String, String>> onSubmit,
                                      @NotNull Consumer<Player> onBack) {
        List<DialogInput> inputs = new ArrayList<>();
        for (FormField field : model.fields()) {
            int maxLength = field.kind() == FormField.Kind.PLAYER ? PLAYER_NAME_LENGTH : model.maxLength();
            TextDialogInput.Builder input = DialogInput.text(field.key(), field.label()).width(FORM_WIDTH)
                    .maxLength(maxLength)
                    // The client rejects an initial value longer than the input allows.
                    .initial(field.initial().length() > maxLength ? field.initial().substring(0, maxLength)
                            : field.initial());
            if (field.kind() == FormField.Kind.TEXT) {
                input.multiline(TextDialogInput.MultilineOptions.create(model.maxLines(), null));
            }
            inputs.add(input.build());
        }
        ActionButton submit = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_SUBMIT))
                .action(click((player, response) -> {
                    Map<String, String> typed = new HashMap<>();
                    for (FormField field : model.fields()) {
                        typed.put(field.key(), text(response, field.key()));
                    }
                    onSubmit.accept(player, typed);
                })).build();
        ActionButton back = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_BACK))
                .action(click((player, response) -> onBack.accept(player))).build();
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .inputs(inputs)
                .build();
        return dialog(base, DialogType.confirmation(submit, back));
    }

    public @NotNull Dialog queuePage(@NotNull QueuePageModel model, @NotNull BiConsumer<Player, Long> onOpen,
                                     @NotNull BiConsumer<Player, Integer> onPage) {
        List<ActionButton> buttons = new ArrayList<>();
        for (QueueRow row : model.rows()) {
            buttons.add(ActionButton.builder(row.label()).tooltip(row.tooltip()).width(ROW_WIDTH)
                    .action(click((player, response) -> onOpen.accept(player, row.ticketId()))).build());
        }
        model.previousPage().ifPresent(page -> buttons.add(
                ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_QUEUE_PREVIOUS)).width(ROW_WIDTH)
                        .action(click((player, response) -> onPage.accept(player, page))).build()));
        model.nextPage().ifPresent(page -> buttons.add(
                ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_QUEUE_NEXT)).width(ROW_WIDTH)
                        .action(click((player, response) -> onPage.accept(player, page))).build()));
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(List.of(DialogBody.plainMessage(model.subtitle(), ROW_WIDTH)))
                .build();
        ActionButton close = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_CLOSE)).build();
        if (buttons.isEmpty()) {
            // A multi-action dialog must have at least one button.
            return dialog(base, DialogType.notice(close));
        }
        return dialog(base, DialogType.multiAction(buttons).columns(1).exitAction(close).build());
    }

    /**
     * One ticket, with what the viewer may do to it.
     *
     * @param onClaim  null when the viewer may not claim this ticket
     * @param onReject null when the viewer may not reject this ticket
     */
    public @NotNull Dialog ticketDetail(@NotNull Component title, @NotNull List<Component> lines,
                                        @Nullable Consumer<Player> onClaim, @Nullable Consumer<Player> onReject,
                                        @NotNull Consumer<Player> onBack) {
        List<DialogBody> body = new ArrayList<>();
        for (Component line : lines) {
            body.add(DialogBody.plainMessage(line, ROW_WIDTH));
        }
        List<ActionButton> buttons = new ArrayList<>();
        if (onClaim != null) {
            buttons.add(ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_QUEUE_CLAIM))
                    .action(click((player, response) -> onClaim.accept(player))).build());
        }
        if (onReject != null) {
            buttons.add(ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_QUEUE_REJECT))
                    .action(click((player, response) -> onReject.accept(player))).build());
        }
        ActionButton back = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_BACK))
                .action(click((player, response) -> onBack.accept(player))).build();
        DialogBase base = DialogBase.builder(title)
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(body)
                .build();
        if (buttons.isEmpty()) {
            return dialog(base, DialogType.notice(back));
        }
        return dialog(base, DialogType.multiAction(buttons).columns(2).exitAction(back).build());
    }

    /** A read-only screen of lines with one extra button, such as a finished ticket with its transcript. */
    public @NotNull Dialog detailWithButton(@NotNull Component title, @NotNull List<Component> lines,
                                            @NotNull Component buttonLabel, @NotNull Consumer<Player> onButton,
                                            @NotNull Consumer<Player> onBack) {
        List<DialogBody> body = new ArrayList<>();
        for (Component line : lines) {
            body.add(DialogBody.plainMessage(line, ROW_WIDTH));
        }
        ActionButton button = ActionButton.builder(buttonLabel)
                .action(click((player, response) -> onButton.accept(player))).build();
        ActionButton back = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_BACK))
                .action(click((player, response) -> onBack.accept(player))).build();
        DialogBase base = DialogBase.builder(title)
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(body)
                .build();
        return dialog(base, DialogType.multiAction(List.of(button)).columns(1).exitAction(back).build());
    }

    public @NotNull Dialog reject(@NotNull RejectModel model, @NotNull BiConsumer<Player, String> onReason,
                                  @NotNull Consumer<Player> onBack) {
        List<ActionButton> buttons = new ArrayList<>();
        for (String reason : model.presetReasons()) {
            // Component.text never parses its content, so a reason is shown exactly as configured.
            buttons.add(ActionButton.builder(Component.text(reason)).width(ROW_WIDTH)
                    .action(click((player, response) -> onReason.accept(player, reason))).build());
        }
        buttons.add(ActionButton.builder(model.customSubmit()).width(ROW_WIDTH)
                .action(click((player, response) -> onReason.accept(player, text(response, REASON_INPUT)))).build());
        TextDialogInput custom = DialogInput.text(REASON_INPUT, model.customLabel()).width(ROW_WIDTH)
                .maxLength(REASON_LENGTH).build();
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .inputs(List.of(custom))
                .build();
        ActionButton back = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_BACK))
                .action(click((player, response) -> onBack.accept(player))).build();
        return dialog(base, DialogType.multiAction(buttons).columns(1).exitAction(back).build());
    }

    public @NotNull Dialog escalate(@NotNull EscalateModel model, @NotNull BiConsumer<Player, UUID> onChosen) {
        List<ActionButton> buttons = new ArrayList<>();
        for (EscalateRow row : model.rows()) {
            buttons.add(ActionButton.builder(row.label()).width(ROW_WIDTH)
                    .action(click((player, response) -> onChosen.accept(player, row.staff()))).build());
        }
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(List.of(DialogBody.plainMessage(model.body(), ROW_WIDTH)))
                .build();
        ActionButton cancel = ActionButton.builder(this.messages.messageFor(MessageKeys.ESCALATE_CANCEL)).build();
        return dialog(base, DialogType.multiAction(buttons).columns(1).exitAction(cancel).build());
    }

    /** What the mentor dialog's Add button does with the two names typed. */
    @FunctionalInterface
    public interface MentorAdd {
        void typed(@NotNull Player player, @NotNull String mentor, @NotNull String mentee);
    }

    public @NotNull Dialog mentors(@NotNull MentorModel model, @NotNull MentorAdd onAdd,
                                   @NotNull BiConsumer<Player, MentorRow> onRemove) {
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_ADD)).width(ROW_WIDTH)
                .action(click((player, response) -> onAdd.typed(player, text(response, MENTOR_INPUT),
                        text(response, MENTEE_INPUT)))).build());
        for (MentorRow row : model.rows()) {
            buttons.add(ActionButton.builder(row.label()).width(ROW_WIDTH)
                    .tooltip(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_ROW_TOOLTIP))
                    .action(click((player, response) -> onRemove.accept(player, row))).build());
        }
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(List.of(DialogBody.plainMessage(model.body(), ROW_WIDTH)))
                .inputs(List.of(
                        DialogInput.text(MENTOR_INPUT, this.messages.messageFor(MessageKeys.MENTOR_DIALOG_MENTOR_LABEL))
                                .width(ROW_WIDTH).maxLength(PLAYER_NAME_LENGTH).build(),
                        DialogInput.text(MENTEE_INPUT, this.messages.messageFor(MessageKeys.MENTOR_DIALOG_MENTEE_LABEL))
                                .width(ROW_WIDTH).maxLength(PLAYER_NAME_LENGTH).build()))
                .build();
        ActionButton close = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_CLOSE)).build();
        return dialog(base, DialogType.multiAction(buttons).columns(1).exitAction(close).build());
    }

    public @NotNull Dialog shop(@NotNull ShopModel model, @NotNull BiConsumer<Player, String> onReward) {
        List<ActionButton> buttons = new ArrayList<>();
        for (ShopRow row : model.rows()) {
            buttons.add(ActionButton.builder(row.label()).tooltip(row.tooltip()).width(ROW_WIDTH)
                    .action(click((player, response) -> onReward.accept(player, row.rewardId()))).build());
        }
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(List.of(DialogBody.plainMessage(model.subtitle(), ROW_WIDTH)))
                .build();
        ActionButton close = ActionButton.builder(this.messages.messageFor(MessageKeys.DIALOG_CLOSE)).build();
        if (buttons.isEmpty()) {
            return dialog(base, DialogType.notice(close));
        }
        return dialog(base, DialogType.multiAction(buttons).columns(1).exitAction(close).build());
    }

    /** A yes-or-no question. Cancelling, or closing the dialog, does nothing. */
    public @NotNull Dialog confirm(@NotNull ConfirmModel model, @NotNull Consumer<Player> onConfirm) {
        ActionButton confirm = ActionButton.builder(model.confirmLabel())
                .action(click((player, response) -> onConfirm.accept(player))).build();
        ActionButton cancel = ActionButton.builder(model.cancelLabel()).build();
        DialogBase base = DialogBase.builder(model.title())
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(List.of(DialogBody.plainMessage(model.body(), ROW_WIDTH)))
                .build();
        return dialog(base, DialogType.confirmation(confirm, cancel));
    }

    private static @NotNull Dialog dialog(@NotNull DialogBase base, @NotNull DialogType type) {
        return Dialog.create(factory -> factory.empty().base(base).type(type));
    }

    private static @NotNull DialogAction click(@NotNull BiConsumer<Player, DialogResponseView> handler) {
        return DialogAction.customClick((response, audience) -> {
            if (audience instanceof Player player) {
                handler.accept(player, response);
            }
        }, CLICK);
    }

    /** What the player typed into an input; empty when the dialog has no such input. */
    private static @NotNull String text(@NotNull DialogResponseView response, @NotNull String key) {
        String value = response.getText(key);
        return value == null ? "" : value;
    }
}
