package dev.powertodiumx.forms;

public sealed interface FormResponse permits SimpleFormResponse, ModalFormResponse, CustomFormResponse {
}
