package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.List;

public record CustomFormResponse(List<FormValue> values) implements FormResponse {
    public CustomFormResponse {
        Preconditions.requireNonNull(values, "values");
        values = List.copyOf(values);
    }
}
