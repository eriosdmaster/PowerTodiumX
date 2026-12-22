package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record Slider(String name, String label, double min, double max, double step, double defaultValue) implements FormElement {
    public Slider {
        name = Preconditions.requireNotBlank(name, "name");
        label = Preconditions.requireNotBlank(label, "label");
        if (min >= max) {
            throw new IllegalArgumentException("min must be less than max");
        }
        if (step <= 0) {
            throw new IllegalArgumentException("step must be positive");
        }
        if (defaultValue < min || defaultValue > max || !isAligned(defaultValue, min, step)) {
            throw new IllegalArgumentException("defaultValue is outside the slider range or step");
        }
    }

    @Override
    public FormValue validate(FormValue value) {
        Preconditions.requireNonNull(value, "value");
        if (!(value instanceof SliderValue slider)) {
            throw new IllegalArgumentException("Slider " + name + " expects a numeric value");
        }
        if (slider.value() < min || slider.value() > max || !isAligned(slider.value(), min, step)) {
            throw new IllegalArgumentException("Slider value is outside the range or step: " + slider.value());
        }
        return slider;
    }

    private static boolean isAligned(double value, double min, double step) {
        double steps = (value - min) / step;
        return Math.abs(steps - Math.rint(steps)) < 1.0E-9;
    }
}
