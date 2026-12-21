package dev.powertodiumx.forms;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleFormTest {
    @Test
    void createsValidResponses() {
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First", "Second"));

        assertEquals(1, form.respond(1).selectedButton().orElseThrow());
        assertTrue(form.close().isClosed());
    }

    @Test
    void rejectsInvalidButtonIndex() {
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First"));

        assertThrows(IllegalArgumentException.class, () -> form.respond(-1));
        assertThrows(IllegalArgumentException.class, () -> form.respond(1));
    }

    @Test
    void rejectsDirectlyConstructedInvalidResponse() {
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First"));

        assertThrows(IllegalArgumentException.class,
                () -> form.validate(new SimpleFormResponse(OptionalInt.of(1))));
    }

    @Test
    void rejectsEmptyButtons() {
        assertThrows(IllegalArgumentException.class, () -> new SimpleForm("Title", "Content", List.of()));
    }
}
