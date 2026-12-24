package com.minecraftcitiesnetwork.tickers.notifications;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Writes suggested default channels for the ticket notifications. player-notifications reads
 * defaults only from its own delivery-defaults.yml, which the server owner owns, and it offers no
 * way for another plugin to set them. So this is a snippet to copy across, rewritten on every
 * start so it always matches this version.
 */
public final class DefaultsSnippetWriter {

    private DefaultsSnippetWriter() {
    }

    public static @NotNull String snippet() {
        StringBuilder snippet = new StringBuilder("""
                # Suggested default channels for ticket notifications.
                #
                # Copy the entries below into plugins/PlayerNotifications/delivery-defaults.yml, then
                # run that plugin's reload. They apply only to people who have not chosen for
                # themselves. This file is rewritten every time the server starts: edit the copy.
                """);
        for (NoticeKind kind : NoticeKind.values()) {
            snippet.append("\n# ").append(kind.label()).append('\n').append(kind.key()).append(":\n");
            channels(kind).forEach(channel -> snippet.append("  - ").append(channel).append('\n'));
        }
        return snippet.toString();
    }

    /** Discord DMs are for what staff should be nudged about even when tabbed away. */
    private static @NotNull List<String> channels(@NotNull NoticeKind kind) {
        return switch (kind) {
            // Staff in game already have the live alert, and those who join are told what is waiting.
            case NEW -> List.of("discord-dm");
            case ESCALATION -> List.of("chat", "discord-dm");
            case CLAIMED, HOLD, CLOSED, ENDED -> List.of("chat");
        };
    }

    /** @return the file that was written */
    public static @NotNull Path write(@NotNull Path moduleFolder) throws IOException {
        Path file = moduleFolder.resolve("defaults").resolve("delivery-defaults.yml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, snippet(), StandardCharsets.UTF_8);
        return file;
    }
}
