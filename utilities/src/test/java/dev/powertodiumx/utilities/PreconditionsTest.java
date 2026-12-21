package dev.powertodiumx.utilities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PreconditionsTest {
    @Test
    void returnsNonNullValue() {
        assertEquals("value", Preconditions.requireNotBlank("value", "value"));
    }

    @Test
    void rejectsBlankValue() {
        assertThrows(IllegalArgumentException.class, () -> Preconditions.requireNotBlank(" ", "value"));
    }

    @Test
    void rejectsInvalidState() {
        assertThrows(IllegalStateException.class, () -> Preconditions.checkState(false, "invalid"));
    }
}
