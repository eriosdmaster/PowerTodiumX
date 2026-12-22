package dev.powertodiumx.forms;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CustomFormTest {
    @Test
    void validatesCustomResponse() {
        CustomForm form = new CustomForm("Custom", List.of(
                new TextInput("name", "Name", "", ""),
                new Dropdown("color", "Color", List.of("Red", "Blue"), 0),
                new Slider("level", "Level", 0, 10, 1, 0),
                new Toggle("enabled", "Enabled", false)));

        CustomFormResponse response = form.respond(List.of(
                new TextValue("Alex"),
                new DropdownValue(1),
                new SliderValue(2),
                new ToggleValue(true)));

        assertEquals(4, response.values().size());
        assertEquals(new TextValue("Alex"), response.values().get(0));
        assertEquals(new DropdownValue(1), response.values().get(1));
        assertEquals(new SliderValue(2), response.values().get(2));
        assertEquals(new ToggleValue(true), response.values().get(3));
    }

    @Test
    void rejectsWrongValueCount() {
        CustomForm form = new CustomForm("Custom", List.of(new Toggle("enabled", "Enabled", false)));

        assertThrows(IllegalArgumentException.class, () -> form.respond(List.of()));
    }

    @Test
    void rejectsInvalidDropdownIndex() {
        Dropdown dropdown = new Dropdown("color", "Color", List.of("Red", "Blue"), 0);

        assertThrows(IllegalArgumentException.class, () -> dropdown.validate(new DropdownValue(2)));
    }

    @Test
    void rejectsMisalignedSliderValue() {
        Slider slider = new Slider("level", "Level", 0, 10, 1, 0);

        assertThrows(IllegalArgumentException.class, () -> slider.validate(new SliderValue(2.5)));
        assertEquals(new SliderValue(2), slider.validate(new SliderValue(2)));
    }

    @Test
    void rejectsMismatchedElementValue() {
        Toggle toggle = new Toggle("enabled", "Enabled", false);

        assertThrows(IllegalArgumentException.class, () -> toggle.validate(new TextValue("yes")));
    }

    @Test
    void rejectsDuplicateElementNames() {
        assertThrows(IllegalArgumentException.class, () -> new CustomForm("Custom", List.of(
                new Toggle("same", "First", false),
                new Toggle("same", "Second", true))));
    }
}
