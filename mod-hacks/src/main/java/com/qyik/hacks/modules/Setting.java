package com.qyik.hacks.modules;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;

/**
 * Generic setting for hack modules. Supports boolean, number, string, and enum types.
 *
 * @param <T> the value type
 */
public class Setting<T> {

    private final String name;
    private final String description;
    private T value;
    private final T defaultValue;
    private T min;
    private T max;
    private Consumer<T> onChange;

    /**
     * Create a setting with name, description, and default value.
     */
    public Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }

    /**
     * Create a number setting with min/max bounds.
     */
    public Setting(String name, String description, T defaultValue, T min, T max) {
        this(name, description, defaultValue);
        this.min = min;
        this.max = max;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public T getValue() {
        return value;
    }

    public void setValue(T value) {
        if (min != null && max != null && value instanceof Number) {
            double v = ((Number) value).doubleValue();
            double lo = ((Number) min).doubleValue();
            double hi = ((Number) max).doubleValue();
            v = Math.max(lo, Math.min(hi, v));

            // Preserve the original type
            if (defaultValue instanceof Double) {
                @SuppressWarnings("unchecked")
                T clamped = (T) Double.valueOf(v);
                this.value = clamped;
            } else if (defaultValue instanceof Float) {
                @SuppressWarnings("unchecked")
                T clamped = (T) Float.valueOf((float) v);
                this.value = clamped;
            } else if (defaultValue instanceof Integer) {
                @SuppressWarnings("unchecked")
                T clamped = (T) Integer.valueOf((int) v);
                this.value = clamped;
            } else if (defaultValue instanceof Long) {
                @SuppressWarnings("unchecked")
                T clamped = (T) Long.valueOf((long) v);
                this.value = clamped;
            } else {
                this.value = value;
            }
        } else {
            this.value = value;
        }

        if (onChange != null) {
            onChange.accept(this.value);
        }
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public T getMin() {
        return min;
    }

    public T getMax() {
        return max;
    }

    public boolean isNumber() {
        return defaultValue instanceof Number;
    }

    public boolean isBoolean() {
        return defaultValue instanceof Boolean;
    }

    public boolean isString() {
        return defaultValue instanceof String;
    }

    public Setting<T> onChange(Consumer<T> callback) {
        this.onChange = callback;
        return this;
    }

    public void reset() {
        setValue(defaultValue);
    }

    /**
     * Serialize this setting's value to JSON.
     */
    public JsonElement toJson() {
        if (value instanceof Boolean b) {
            return new JsonPrimitive(b);
        } else if (value instanceof Number n) {
            return new JsonPrimitive(n);
        } else if (value instanceof String s) {
            return new JsonPrimitive(s);
        } else if (value instanceof Enum<?> e) {
            return new JsonPrimitive(e.name());
        }
        return new JsonPrimitive(value.toString());
    }

    /**
     * Deserialize a JSON element into this setting's value.
     */
    @SuppressWarnings("unchecked")
    public void fromJson(JsonElement element) {
        try {
            if (defaultValue instanceof Boolean) {
                setValue((T) Boolean.valueOf(element.getAsBoolean()));
            } else if (defaultValue instanceof Double) {
                setValue((T) Double.valueOf(element.getAsDouble()));
            } else if (defaultValue instanceof Float) {
                setValue((T) Float.valueOf(element.getAsFloat()));
            } else if (defaultValue instanceof Integer) {
                setValue((T) Integer.valueOf(element.getAsInt()));
            } else if (defaultValue instanceof Long) {
                setValue((T) Long.valueOf(element.getAsLong()));
            } else if (defaultValue instanceof String) {
                setValue((T) element.getAsString());
            } else if (defaultValue instanceof Enum<?>) {
                Class<? extends Enum> enumClass = ((Enum<?>) defaultValue).getDeclaringClass();
                setValue((T) Enum.valueOf(enumClass, element.getAsString()));
            }
        } catch (Exception ignored) {
            // Keep current value if deserialization fails
        }
    }

    @Override
    public String toString() {
        return name + ": " + value;
    }
}
