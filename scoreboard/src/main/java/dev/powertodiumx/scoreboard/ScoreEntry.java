package dev.powertodiumx.scoreboard;

import dev.powertodiumx.utilities.Preconditions;

public record ScoreEntry(String scoreHolder, int score) {
    public ScoreEntry {
        Preconditions.requireNotBlank(scoreHolder, "scoreHolder");
    }
}
