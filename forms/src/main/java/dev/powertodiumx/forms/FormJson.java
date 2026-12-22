package dev.powertodiumx.forms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.powertodiumx.utilities.Preconditions;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

public final class FormJson {
    private FormJson() {
    }

    public static String toJson(Form form) {
        Preconditions.requireNonNull(form, "form");
        JsonObject json = new JsonObject();
        json.addProperty("title", title(form));
        if (form instanceof SimpleForm simple) {
            json.addProperty("type", "form");
            json.addProperty("content", simple.content());
            JsonArray buttons = new JsonArray();
            for (String button : simple.buttons()) {
                JsonObject entry = new JsonObject();
                entry.addProperty("text", button);
                buttons.add(entry);
            }
            json.add("buttons", buttons);
        } else if (form instanceof ModalForm modal) {
            json.addProperty("type", "modal");
            json.addProperty("content", modal.content());
            json.addProperty("button1", modal.yesText());
            json.addProperty("button2", modal.noText());
        } else if (form instanceof CustomForm custom) {
            json.addProperty("type", "custom_form");
            JsonArray content = new JsonArray();
            for (FormElement element : custom.elements()) {
                content.add(elementJson(element));
            }
            json.add("content", content);
        } else {
            throw new IllegalArgumentException("Unsupported form type: " + form.getClass().getName());
        }
        return json.toString();
    }

    public static FormResponse responseFromJson(Form form, String data) {
        Preconditions.requireNonNull(form, "form");
        if (data == null || data.isBlank() || "null".equals(data.trim())) {
            return closed(form);
        }
        JsonElement json = JsonParser.parseString(data);
        if (form instanceof SimpleForm simple) {
            return new SimpleFormResponse(OptionalInt.of(intValue(json, "simple form response")));
        }
        if (form instanceof ModalForm modal) {
            return new ModalFormResponse(booleanValue(json, "message form response")
                    ? ModalFormResponse.Decision.CONFIRMED : ModalFormResponse.Decision.DENIED);
        }
        if (form instanceof CustomForm custom) {
            if (!json.isJsonArray()) {
                throw new IllegalArgumentException("Custom form response must be a JSON array");
            }
            JsonArray values = json.getAsJsonArray();
            if (values.size() != custom.elements().size()) {
                throw new IllegalArgumentException("Expected " + custom.elements().size() + " values but received "
                        + values.size());
            }
            List<FormValue> parsed = new ArrayList<>();
            for (int index = 0; index < custom.elements().size(); index++) {
                parsed.add(value(custom.elements().get(index), values.get(index)));
            }
            return new CustomFormResponse(parsed);
        }
        throw new IllegalArgumentException("Unsupported form type: " + form.getClass().getName());
    }

    private static FormResponse closed(Form form) {
        if (form instanceof SimpleForm simple) {
            return simple.close();
        }
        if (form instanceof ModalForm modal) {
            return modal.close();
        }
        if (form instanceof CustomForm custom) {
            List<FormValue> defaults = new ArrayList<>();
            for (FormElement element : custom.elements()) {
                defaults.add(defaultValue(element));
            }
            return new CustomFormResponse(defaults);
        }
        throw new IllegalArgumentException("Unsupported form type: " + form.getClass().getName());
    }

    private static JsonObject elementJson(FormElement element) {
        JsonObject json = new JsonObject();
        json.addProperty("text", element.label());
        if (element instanceof TextInput input) {
            json.addProperty("type", "input");
            json.addProperty("placeholder", input.placeholder());
            json.addProperty("default", input.defaultValue());
        } else if (element instanceof Dropdown dropdown) {
            json.addProperty("type", "dropdown");
            JsonArray options = new JsonArray();
            dropdown.options().forEach(options::add);
            json.add("options", options);
            json.addProperty("default_index", dropdown.defaultIndex());
        } else if (element instanceof Slider slider) {
            json.addProperty("type", "slider");
            json.addProperty("min", slider.min());
            json.addProperty("max", slider.max());
            json.addProperty("step", slider.step());
            json.addProperty("default", slider.defaultValue());
        } else if (element instanceof Toggle toggle) {
            json.addProperty("type", "toggle");
            json.addProperty("default", toggle.defaultValue());
        } else {
            throw new IllegalArgumentException("Unsupported form element: " + element.getClass().getName());
        }
        return json;
    }

    private static FormValue value(FormElement element, JsonElement json) {
        if (element instanceof TextInput) {
            return new TextValue(stringValue(json, "text input response"));
        }
        if (element instanceof Dropdown) {
            return new DropdownValue(intValue(json, "dropdown response"));
        }
        if (element instanceof Slider) {
            return new SliderValue(numberValue(json, "slider response"));
        }
        if (element instanceof Toggle) {
            return new ToggleValue(booleanValue(json, "toggle response"));
        }
        throw new IllegalArgumentException("Unsupported form element: " + element.getClass().getName());
    }

    private static FormValue defaultValue(FormElement element) {
        if (element instanceof TextInput input) {
            return new TextValue(input.defaultValue());
        }
        if (element instanceof Dropdown dropdown) {
            return new DropdownValue(dropdown.defaultIndex());
        }
        if (element instanceof Slider slider) {
            return new SliderValue(slider.defaultValue());
        }
        if (element instanceof Toggle toggle) {
            return new ToggleValue(toggle.defaultValue());
        }
        throw new IllegalArgumentException("Unsupported form element: " + element.getClass().getName());
    }

    private static String title(Form form) {
        if (form instanceof SimpleForm simple) {
            return simple.title();
        }
        if (form instanceof ModalForm modal) {
            return modal.title();
        }
        if (form instanceof CustomForm custom) {
            return custom.title();
        }
        throw new IllegalArgumentException("Unsupported form type: " + form.getClass().getName());
    }

    private static int intValue(JsonElement json, String description) {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            return json.getAsInt();
        }
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            return Integer.parseInt(json.getAsString());
        }
        throw new IllegalArgumentException("Invalid " + description + ": expected a number");
    }

    private static double numberValue(JsonElement json, String description) {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            return json.getAsDouble();
        }
        throw new IllegalArgumentException("Invalid " + description + ": expected a number");
    }

    private static boolean booleanValue(JsonElement json, String description) {
        if (json.isJsonPrimitive()) {
            JsonPrimitive primitive = json.getAsJsonPrimitive();
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isString()) {
                return Boolean.parseBoolean(primitive.getAsString());
            }
        }
        throw new IllegalArgumentException("Invalid " + description + ": expected a boolean");
    }

    private static String stringValue(JsonElement json, String description) {
        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            return json.getAsString();
        }
        throw new IllegalArgumentException("Invalid " + description + ": expected a string");
    }
}
