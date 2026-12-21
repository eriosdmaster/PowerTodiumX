package dev.powertodiumx.events;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class EventBusTest {
    @Test
    void notifiesListenersInPriorityOrder() {
        EventBus eventBus = new EventBus();
        List<String> calls = new ArrayList<>();
        eventBus.register(TestEvent.class, EventPriority.NORMAL, event -> calls.add("normal"));
        eventBus.register(TestEvent.class, EventPriority.LOW, event -> calls.add("low"));
        eventBus.register(TestEvent.class, EventPriority.HIGH, event -> calls.add("high"));

        eventBus.publish(new TestEvent());

        assertEquals(List.of("low", "normal", "high"), calls);
    }

    @Test
    void skipsCancelledEventExceptForMonitorListeners() {
        EventBus eventBus = new EventBus();
        AtomicInteger normalCalls = new AtomicInteger();
        AtomicInteger monitorCalls = new AtomicInteger();
        eventBus.register(TestEvent.class, EventPriority.LOW, event -> event.setCancelled(true));
        eventBus.register(TestEvent.class, EventPriority.NORMAL, event -> normalCalls.incrementAndGet());
        eventBus.register(TestEvent.class, EventPriority.MONITOR, event -> monitorCalls.incrementAndGet());
        TestEvent event = new TestEvent();

        eventBus.publish(event);

        assertEquals(0, normalCalls.get());
        assertEquals(1, monitorCalls.get());
    }

    @Test
    void unregistersListener() throws Exception {
        EventBus eventBus = new EventBus();
        AtomicInteger calls = new AtomicInteger();
        AutoCloseable registration = eventBus.register(TestEvent.class, EventPriority.NORMAL, event -> calls.incrementAndGet());
        registration.close();

        eventBus.publish(new TestEvent());

        assertEquals(0, calls.get());
    }

    @Test
    void continuesDispatchAfterListenerFailure() {
        EventBus eventBus = new EventBus();
        AtomicInteger calls = new AtomicInteger();
        eventBus.register(TestEvent.class, EventPriority.LOW, event -> {
            throw new IllegalStateException("failure");
        });
        eventBus.register(TestEvent.class, EventPriority.NORMAL, event -> calls.incrementAndGet());

        assertDoesNotThrow(() -> eventBus.publish(new TestEvent()));
        assertEquals(1, calls.get());
    }

    private static final class TestEvent implements CancellableEvent {
        private boolean cancelled;

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public void setCancelled(boolean cancelled) {
            this.cancelled = cancelled;
        }
    }
}
