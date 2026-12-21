package dev.powertodiumx.forms;

public sealed interface Form permits SimpleForm, ModalForm, CustomForm {
    String title();
}
