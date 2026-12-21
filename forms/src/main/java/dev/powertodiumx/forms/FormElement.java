package dev.powertodiumx.forms;

public sealed interface FormElement permits TextInput, Dropdown, Slider, Toggle {
    String name();

    String label();

    FormValue validate(FormValue value);
}
