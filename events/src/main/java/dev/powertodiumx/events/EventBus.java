package dev.powertodiumx.events;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

public final class EventBus {
    private static final System.Logger LOGGER = System.getLogger(EventBus.class.getName());

    private final Map<Class<?>, CopyOnWriteArrayList<ListenerRegistration<?>>> listeners = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public <T extends Event> AutoCloseable register(Class<T> eventType, EventPriority priority, EventListener<? super T> listener) {
        Preconditions.requireNonNull(eventType, "eventType");
        Preconditions.requireNonNull(priority, "priority");
        Preconditions.requireNonNull(listener, "listener");
        ListenerRegistration<T> registration = new ListenerRegistration<>(eventType, priority, listener, sequence.incrementAndGet());
        listeners.computeIfAbsent(eventType, ignored -> new CopyOnWriteArrayList<>()).add(registration);
        sort(eventType);
        return registration;
    }

    public <T extends Event> void publish(T event) {
        Preconditions.requireNonNull(event, "event");
        CopyOnWriteArrayList<ListenerRegistration<?>> registered = listeners.get(event.getClass());
        if (registered == null) {
            return;
        }
        for (ListenerRegistration<?> registration : registered) {
            if (event instanceof CancellableEvent cancellable
                    && cancellable.isCancelled()
                    && registration.priority != EventPriority.MONITOR) {
                continue;
            }
            registration.dispatch(event);
        }
    }

    private <T extends Event> void sort(Class<T> eventType) {
        listeners.get(eventType).sort(Comparator
                .comparingInt((ListenerRegistration<?> registration) -> registration.priority.ordinal())
                .thenComparingLong(registration -> registration.sequence));
    }

    private final class ListenerRegistration<T extends Event> implements AutoCloseable {
        private final Class<T> eventType;
        private final EventPriority priority;
        private final EventListener<? super T> listener;
        private final long sequence;

        private ListenerRegistration(Class<T> eventType, EventPriority priority, EventListener<? super T> listener, long sequence) {
            this.eventType = eventType;
            this.priority = priority;
            this.listener = listener;
            this.sequence = sequence;
        }

        private void dispatch(Event event) {
            try {
                listener.onEvent(eventType.cast(event));
            } catch (RuntimeException exception) {
                LOGGER.log(System.Logger.Level.ERROR, "Event listener failed for " + eventType.getName(), exception);
            }
        }

        @Override
        public void close() {
            CopyOnWriteArrayList<ListenerRegistration<?>> registered = listeners.get(eventType);
            if (registered != null) {
                registered.remove(this);
            }
        }
    }
}
