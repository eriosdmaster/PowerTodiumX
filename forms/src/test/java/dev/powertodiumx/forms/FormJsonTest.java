package dev.powertodiumx.forms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FormJsonTest {
    @Test
    void serializesSimpleFormAndParsesResponses() {
        SimpleForm form = new SimpleForm("Title", "Content", List.of("First", "Second"));

        JsonObject json = JsonParser.parseString(FormJson.toJson(form)).getAsJsonObject();
        assertEquals("form", json.get("type").getAsString());
        assertEquals("Title", json.get("title").getAsString());
        assertEquals("Content", json.get("content").getAsString());
        assertEquals(2, json.getAsJsonArray("buttons").size());
        assertEquals("Second", json.getAsJsonArray("buttons").get(1).getAsJsonObject().get("text").getAsString());

        FormResponse response = FormJson.responseFromJson(form, "1");
        assertEquals(new SimpleFormResponse(OptionalInt.of(1)), response);
        assertEquals(new SimpleFormResponse(OptionalInt.empty()), FormJson.responseFromJson(form, null));
        assertThrows(IllegalArgumentException.class, () -> FormJson.responseFromJson(form, "\"text\""));
    }

    @Test
    void serializesMessageFormAndParsesDecisions() {
        ModalForm form = new ModalForm("Title", "Continue?", "Yes", "No");

        JsonObject json = JsonParser.parseString(FormJson.toJson(form)).getAsJsonObject();
        assertEquals("modal", json.get("type").getAsString());
        assertEquals("Yes", json.get("button1").getAsString());
        assertEquals("No", json.get("button2").getAsString());

        assertEquals(new ModalFormResponse(ModalFormResponse.Decision.CONFIRMED),
                FormJson.responseFromJson(form, "true"));
        assertEquals(new ModalFormResponse(ModalFormResponse.Decision.DENIED),
                FormJson.responseFromJson(form, "false"));
        assertEquals(new ModalFormResponse(ModalFormResponse.Decision.CLOSED),
                FormJson.responseFromJson(form, null));
    }

    @Test
    void serializesCustomFormAndParsesTypedValues() {
        CustomForm form = new CustomForm("Modal", List.of(
                new TextInput("name", "Name", "Type", "Alex"),
                new Dropdown("mode", "Mode", List.of("a", "b"), 1),
                new Slider("level", "Level", 0, 10, 1, 5),
                new Toggle("enabled", "Enabled", true)));

        JsonObject json = JsonParser.parseString(FormJson.toJson(form)).getAsJsonObject();
        assertEquals("custom_form", json.get("type").getAsString());
        var content = json.getAsJsonArray("content");
        assertEquals(4, content.size());
        assertEquals("input", content.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("Type", content.get(0).getAsJsonObject().get("placeholder").getAsString());
        assertEquals("dropdown", content.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals(1, content.get(1).getAsJsonObject().get("default_index").getAsInt());
        assertEquals("slider", content.get(2).getAsJsonObject().get("type").getAsString());
        assertEquals(5.0, content.get(2).getAsJsonObject().get("default").getAsDouble());
        assertEquals("toggle", content.get(3).getAsJsonObject().get("type").getAsString());
        assertTrue(content.get(3).getAsJsonObject().get("default").getAsBoolean());

        CustomFormResponse response = (CustomFormResponse) FormJson.responseFromJson(form, "[\"Bob\",0,6,false]");
        assertEquals(List.of(new TextValue("Bob"), new DropdownValue(0), new SliderValue(6), new ToggleValue(false)),
                response.values());
        assertEquals(response, form.validate(response));

        CustomFormResponse closed = (CustomFormResponse) FormJson.responseFromJson(form, null);
        assertEquals(List.of(new TextValue("Alex"), new DropdownValue(1), new SliderValue(5), new ToggleValue(true)),
                closed.values());
        assertThrows(IllegalArgumentException.class, () -> FormJson.responseFromJson(form, "[1]"));
    }
}
