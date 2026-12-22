package dev.powertodiumx.scoreboard;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

public final class Scoreboard {
    private final Map<String, ScoreboardObjective> objectives = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Integer>> scores = new ConcurrentHashMap<>();

    public void registerObjective(ScoreboardObjective objective) {
        Preconditions.requireNonNull(objective, "objective");
        ScoreboardObjective existing = objectives.putIfAbsent(objective.name(), objective);
        if (existing != null) {
            throw new IllegalArgumentException("Objective already registered: " + objective.name());
        }
    }

    public boolean unregisterObjective(String name) {
        Preconditions.requireNotBlank(name, "name");
        ScoreboardObjective removed = objectives.remove(name);
        if (removed != null) {
            scores.remove(name);
            return true;
        }
        return false;
    }

    public Optional<ScoreboardObjective> getObjective(String name) {
        Preconditions.requireNotBlank(name, "name");
        return Optional.ofNullable(objectives.get(name));
    }

    public List<ScoreboardObjective> getObjectives() {
        return objectives.values().stream()
                .sorted(Comparator.comparing(ScoreboardObjective::name))
                .toList();
    }

    public void setScore(String scoreHolder, String objectiveName, int score) {
        Preconditions.requireNotBlank(scoreHolder, "scoreHolder");
        Preconditions.requireNotBlank(objectiveName, "objectiveName");
        requireObjective(objectiveName);
        scores.computeIfAbsent(objectiveName, ignored -> new ConcurrentHashMap<>())
                .put(scoreHolder, score);
    }

    public OptionalInt getScore(String scoreHolder, String objectiveName) {
        Preconditions.requireNotBlank(scoreHolder, "scoreHolder");
        Preconditions.requireNotBlank(objectiveName, "objectiveName");
        requireObjective(objectiveName);
        Map<String, Integer> objectiveScores = scores.get(objectiveName);
        if (objectiveScores == null) {
            return OptionalInt.empty();
        }
        Integer score = objectiveScores.get(scoreHolder);
        return score == null ? OptionalInt.empty() : OptionalInt.of(score);
    }

    public boolean removeScore(String scoreHolder, String objectiveName) {
        Preconditions.requireNotBlank(scoreHolder, "scoreHolder");
        Preconditions.requireNotBlank(objectiveName, "objectiveName");
        requireObjective(objectiveName);
        Map<String, Integer> objectiveScores = scores.get(objectiveName);
        return objectiveScores != null && objectiveScores.remove(scoreHolder) != null;
    }

    public void clearScores(String objectiveName) {
        Preconditions.requireNotBlank(objectiveName, "objectiveName");
        requireObjective(objectiveName);
        scores.remove(objectiveName);
    }

    public List<ScoreEntry> getScores(String objectiveName) {
        Preconditions.requireNotBlank(objectiveName, "objectiveName");
        ScoreboardObjective objective = requireObjective(objectiveName);
        Map<String, Integer> objectiveScores = scores.get(objectiveName);
        if (objectiveScores == null) {
            return List.of();
        }
        return objectiveScores.entrySet().stream()
                .map(entry -> new ScoreEntry(entry.getKey(), entry.getValue()))
                .sorted(comparator(objective))
                .toList();
    }

    private ScoreboardObjective requireObjective(String name) {
        ScoreboardObjective objective = objectives.get(name);
        if (objective == null) {
            throw new IllegalArgumentException("Unknown scoreboard objective: " + name);
        }
        return objective;
    }

    private static Comparator<ScoreEntry> comparator(ScoreboardObjective objective) {
        Comparator<ScoreEntry> byScore = Comparator.comparingInt(ScoreEntry::score);
        if (objective.sortOrder() == ScoreboardSortOrder.DESCENDING) {
            byScore = byScore.reversed();
        }
        return byScore.thenComparing(ScoreEntry::scoreHolder);
    }
}
