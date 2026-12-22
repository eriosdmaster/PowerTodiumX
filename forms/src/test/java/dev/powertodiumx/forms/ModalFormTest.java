package dev.powertodiumx.forms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModalFormTest {
    @Test
    void createsAllResponseTypes() {
        ModalForm form = new ModalForm("Title", "Content", "Yes", "No");

        assertEquals(ModalFormResponse.Decision.CONFIRMED, form.confirm().decision());
        assertEquals(ModalFormResponse.Decision.DENIED, form.deny().decision());
        assertEquals(ModalFormResponse.Decision.CLOSED, form.close().decision());
    }
}
