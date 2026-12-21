package dev.powertodiumx.forms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FormManagerTest {
    @Test
    void sendsAndSubmitsForm() {
        List<String> sentIds = new ArrayList<>();
        FormSender sender = new FormSender() {
            @Override
            public String getName() {
                return "test";
            }

            @Override
            public void sendForm(String formId, Form form) {
                sentIds.add(formId);
            }
        };
        AtomicReference<FormResponse> callbackResponse = new AtomicReference<>();
        FormManager manager = new FormManager((senderArgument, form, response) -> callbackResponse.set(response));
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First"));

        String formId = manager.send(sender, form);
        assertEquals(1, manager.pendingCount());
        assertEquals(List.of(formId), sentIds);

        manager.submit(formId, form.respond(0));

        assertEquals(0, manager.pendingCount());
        assertEquals(form.respond(0), callbackResponse.get());
        assertThrows(IllegalArgumentException.class, () -> manager.submit(formId, form.respond(0)));
    }

    @Test
    void rejectsMismatchedResponseAndKeepsFormPending() {
        FormSender sender = new FormSender() {
            @Override
            public String getName() {
                return "test";
            }

            @Override
            public void sendForm(String formId, Form form) {
            }
        };
        FormManager manager = new FormManager((senderArgument, form, response) -> {
        });
        ModalForm form = new ModalForm("Title", "Content", "Yes", "No");
        String formId = manager.send(sender, form);

        assertThrows(IllegalArgumentException.class,
                () -> manager.submit(formId, new SimpleFormResponse(OptionalInt.of(0))));
        assertEquals(1, manager.pendingCount());

        manager.submit(formId, form.confirm());
        assertEquals(0, manager.pendingCount());
    }

    @Test
    void rejectsUnknownForm() {
        FormManager manager = new FormManager((sender, form, response) -> {
        });
        ModalForm form = new ModalForm("Title", "Content", "Yes", "No");

        assertThrows(IllegalArgumentException.class, () -> manager.submit("999", form.confirm()));
    }

    @Test
    void removesPendingFormWhenSendFails() {
        FormSender failingSender = new FormSender() {
            @Override
            public String getName() {
                return "test";
            }

            @Override
            public void sendForm(String formId, Form form) {
                throw new IllegalStateException("send failed");
            }
        };
        FormManager manager = new FormManager((sender, form, response) -> {
        });
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First"));

        assertThrows(IllegalStateException.class, () -> manager.send(failingSender, form));
        assertEquals(0, manager.pendingCount());
    }
}
