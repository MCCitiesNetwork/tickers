package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** The two names typed into the mentor dialog to add a mentorship. */
public record MentorInput(@NotNull String mentor, @NotNull String mentee) {

    /** @return the two names, trimmed; empty when either box was left blank */
    public static @NotNull Optional<MentorInput> parse(@NotNull String typedMentor, @NotNull String typedMentee) {
        String mentor = typedMentor.strip();
        String mentee = typedMentee.strip();
        if (mentor.isEmpty() || mentee.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MentorInput(mentor, mentee));
    }
}
