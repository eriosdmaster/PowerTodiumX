package dev.powertodiumx.javascriptapi;

import dev.powertodiumx.events.Event;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record JavaScriptEvent(String name, Map<String, Object> data) implements Event {
    public JavaScriptEvent {
        data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }
}
