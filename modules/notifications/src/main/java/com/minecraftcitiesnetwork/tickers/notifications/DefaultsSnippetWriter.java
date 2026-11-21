package com.minecraftcitiesnetwork.tickers.notifications;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * Writes suggested default channels for the ticket notifications. player-notifications reads
 * defaults only from its own delivery-defaults.yml, which the server owner owns, and it offers no
 * way for another plugin to set them. So this is a snippet to copy across, rewritten on every
 * start so it always matches this version.
 */
public final class DefaultsSnippetWriter {

    /** The kinds staff should be nudged about even when tabbed away. */
    private static final Set<NoticeKind> URGENT = EnumSet.of(NoticeKind.NEW, NoticeKind.ESCALATION);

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
            snippet.append("\n# ").append(kind.label()).append('\n').append(kind.key()).append(":\n  - chat\n");
            if (URGENT.contains(kind)) {
                snippet.append("  - discord-dm\n");
            }
        }
        return snippet.toString();
    }

    /** @return the file that was written */
    public static @NotNull Path write(@NotNull Path moduleFolder) throws IOException {
        Path file = moduleFolder.resolve("defaults").resolve("delivery-defaults.yml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, snippet(), StandardCharsets.UTF_8);
        return file;
    }
}
