package dev.powertodiumx.phpruntime;

import dev.powertodiumx.events.Event;
import dev.powertodiumx.utilities.Preconditions;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record PhpEvent(String name, Map<String, Object> data) implements Event {
    public PhpEvent {
        Preconditions.requireNotBlank(name, "name");
        Preconditions.requireNonNull(data, "data");
        data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }
}
