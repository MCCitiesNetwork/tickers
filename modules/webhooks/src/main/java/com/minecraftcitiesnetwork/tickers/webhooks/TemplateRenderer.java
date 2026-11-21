package com.minecraftcitiesnetwork.tickers.webhooks;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** Fills a JSON template's {@code <placeholders>}, escaping each value so the result is still valid JSON. */
public final class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("<([a-z_]+)>");
    private static final int FIRST_PRINTABLE = 0x20;

    private TemplateRenderer() {
    }

    /** A placeholder with no value is replaced by nothing. Values are never looked at for placeholders. */
    public static @NotNull String render(@NotNull String template, @NotNull Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(rendered,
                    Matcher.quoteReplacement(escape(values.getOrDefault(matcher.group(1), ""))));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    /** Escapes text for use inside a JSON string. */
    static @NotNull String escape(@NotNull String text) {
        StringBuilder escaped = new StringBuilder(text.length() + 8);
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < FIRST_PRINTABLE) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
