package dev.powertodiumx.block;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

public final class BlockPropertyRegistry {
    public static final String DEFAULT_RESOURCE = "/powertodiumx/block_properties.json";

    private final Map<String, Map<String, Object>> entries;

    public BlockPropertyRegistry(Map<String, ? extends Map<String, ?>> entries) {
        Preconditions.requireNonNull(entries, "entries");
        Map<String, Map<String, Object>> copy = new TreeMap<>();
        entries.forEach((id, properties) -> {
            Preconditions.requireNotBlank(id, "block id");
            Preconditions.requireNonNull(properties, "properties of " + id);
            Map<String, Object> values = new LinkedHashMap<>();
            properties.forEach((key, value) -> {
                Preconditions.requireNotBlank(key, "property key of " + id);
                values.put(key, scalar(value, id, key));
            });
            copy.put(id, Collections.unmodifiableMap(values));
        });
        this.entries = Collections.unmodifiableMap(copy);
    }

    public static BlockPropertyRegistry empty() {
        return new BlockPropertyRegistry(Map.of());
    }

    public static BlockPropertyRegistry load(Path path) throws IOException {
        Preconditions.requireNonNull(path, "path");
        try (InputStream input = Files.newInputStream(path)) {
            return load(input);
        }
    }

    public static BlockPropertyRegistry load(InputStream input) throws IOException {
        Preconditions.requireNonNull(input, "input");
        JsonElement root = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        if (!root.isJsonObject()) {
            throw new IOException("Block property dataset must be a JSON object keyed by block id");
        }
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject().entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                throw new IOException("Block property entry " + entry.getKey() + " must be a JSON object");
            }
            Map<String, Object> properties = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> property : entry.getValue().getAsJsonObject().entrySet()) {
                properties.put(property.getKey(), gsonValue(property.getValue()));
            }
            entries.put(entry.getKey(), properties);
        }
        return new BlockPropertyRegistry(entries);
    }

    public static BlockPropertyRegistry loadDefault() {
        InputStream input = BlockPropertyRegistry.class.getResourceAsStream(DEFAULT_RESOURCE);
        if (input == null) {
            return empty();
        }
        try (input) {
            return load(input);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load block property dataset " + DEFAULT_RESOURCE, exception);
        }
    }

    public Map<String, Map<String, Object>> entries() {
        return entries;
    }

    public Optional<Map<String, Object>> properties(String blockId) {
        return Optional.ofNullable(entries.get(blockId));
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    private static Object scalar(Object value, String id, String key) {
        if (value == null || value instanceof String || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Number number) {
            double doubled = number.doubleValue();
            if (doubled == Math.rint(doubled) && !Double.isInfinite(doubled)) {
                long longValue = number.longValue();
                if (longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE) {
                    return (int) longValue;
                }
                return longValue;
            }
            return doubled;
        }
        throw new IllegalArgumentException("Block property " + id + "." + key + " must be a string, number or boolean");
    }

    private static Object gsonValue(JsonElement json) throws IOException {
        if (!json.isJsonPrimitive()) {
            throw new IOException("Block property values must be strings, numbers or booleans");
        }
        if (json.getAsJsonPrimitive().isBoolean() || json.getAsJsonPrimitive().isString()) {
            return json.getAsJsonPrimitive().isBoolean() ? json.getAsBoolean() : json.getAsString();
        }
        String raw = json.getAsString();
        try {
            return scalar(Long.valueOf(raw), "number", raw);
        } catch (NumberFormatException ignored) {
            try {
                return Double.valueOf(raw);
            } catch (NumberFormatException invalid) {
                throw new IOException("Invalid numeric block property value: " + raw, invalid);
            }
        }
    }
}
