package dev.powertodiumx.scoreboard;

import dev.powertodiumx.utilities.Preconditions;

public record ScoreboardObjective(String name, String displayName, ScoreboardCriteria criteria, ScoreboardSortOrder sortOrder) {
    public ScoreboardObjective {
        Preconditions.requireNotBlank(name, "name");
        Preconditions.requireNotBlank(displayName, "displayName");
        Preconditions.requireNonNull(criteria, "criteria");
        Preconditions.requireNonNull(sortOrder, "sortOrder");
    }
}
