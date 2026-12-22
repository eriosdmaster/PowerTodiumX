package dev.powertodiumx.scoreboard;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoreboardTest {
    @Test
    void registersAndRetrievesObjectives() {
        Scoreboard scoreboard = new Scoreboard();
        ScoreboardObjective objective = objective("kills", ScoreboardSortOrder.DESCENDING);

        scoreboard.registerObjective(objective);

        assertEquals(objective, scoreboard.getObjective("kills").orElseThrow());
        assertEquals(List.of(objective), scoreboard.getObjectives());
        assertThrows(IllegalArgumentException.class, () -> scoreboard.registerObjective(objective));
    }

    @Test
    void setsGetsAndRemovesScores() {
        Scoreboard scoreboard = new Scoreboard();
        scoreboard.registerObjective(objective("kills", ScoreboardSortOrder.DESCENDING));
        scoreboard.setScore("Alice", "kills", 10);

        assertEquals(OptionalInt.of(10), scoreboard.getScore("Alice", "kills"));
        assertTrue(scoreboard.removeScore("Alice", "kills"));
        assertEquals(OptionalInt.empty(), scoreboard.getScore("Alice", "kills"));
        assertFalse(scoreboard.removeScore("Alice", "kills"));
    }

    @Test
    void sortsScoresAccordingToObjective() {
        Scoreboard scoreboard = new Scoreboard();
        scoreboard.registerObjective(objective("ascending", ScoreboardSortOrder.ASCENDING));
        scoreboard.registerObjective(objective("descending", ScoreboardSortOrder.DESCENDING));
        for (String objective : List.of("ascending", "descending")) {
            scoreboard.setScore("Alice", objective, 5);
            scoreboard.setScore("Bob", objective, 10);
            scoreboard.setScore("Carol", objective, 5);
        }

        assertEquals(List.of("Alice", "Carol", "Bob"), scoreboard.getScores("ascending").stream()
                .map(ScoreEntry::scoreHolder).toList());
        assertEquals(List.of("Bob", "Alice", "Carol"), scoreboard.getScores("descending").stream()
                .map(ScoreEntry::scoreHolder).toList());
    }

    @Test
    void unregisterRemovesObjectiveAndScores() {
        Scoreboard scoreboard = new Scoreboard();
        scoreboard.registerObjective(objective("kills", ScoreboardSortOrder.DESCENDING));
        scoreboard.setScore("Alice", "kills", 10);

        assertTrue(scoreboard.unregisterObjective("kills"));
        assertTrue(scoreboard.getObjective("kills").isEmpty());
        assertFalse(scoreboard.unregisterObjective("kills"));
        assertThrows(IllegalArgumentException.class, () -> scoreboard.getScores("kills"));
    }

    @Test
    void clearScoresKeepsObjective() {
        Scoreboard scoreboard = new Scoreboard();
        scoreboard.registerObjective(objective("kills", ScoreboardSortOrder.DESCENDING));
        scoreboard.setScore("Alice", "kills", 10);

        scoreboard.clearScores("kills");

        assertTrue(scoreboard.getObjective("kills").isPresent());
        assertEquals(OptionalInt.empty(), scoreboard.getScore("Alice", "kills"));
    }

    @Test
    void rejectsUnknownObjective() {
        Scoreboard scoreboard = new Scoreboard();

        assertThrows(IllegalArgumentException.class, () -> scoreboard.setScore("Alice", "missing", 1));
        assertThrows(IllegalArgumentException.class, () -> scoreboard.getScores("missing"));
    }

    private static ScoreboardObjective objective(String name, ScoreboardSortOrder sortOrder) {
        return new ScoreboardObjective(name, name, ScoreboardCriteria.DUMMY, sortOrder);
    }
}
