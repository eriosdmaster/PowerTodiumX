package org.powertodium.api;

import java.util.Map;
import java.util.Objects;

/** Immutable custom block definition; runtime state IDs are assigned by the server registry. */
public record CustomBlockDefinition(String identifier, String displayName, double hardness,
                                    double resistance, boolean solid, boolean transparent,
                                    Map<String, String> states) {
    public CustomBlockDefinition {
        CustomItemDefinition.requireNamespaced(identifier);
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException("displayName is required");
        if (!Double.isFinite(hardness) || hardness < 0 || !Double.isFinite(resistance) || resistance < 0)
            throw new IllegalArgumentException("Hardness and resistance must be finite and non-negative");
        states = Map.copyOf(Objects.requireNonNullElse(states, Map.of()));
    }
}