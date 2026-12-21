package dev.powertodiumx.events;

@FunctionalInterface
public interface EventListener<T extends Event> {
    void onEvent(T event);
}
