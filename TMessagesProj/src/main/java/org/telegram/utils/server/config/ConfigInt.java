package org.telegram.utils.server.config;

import androidx.annotation.NonNull;

import java.util.function.IntSupplier;


public interface ConfigInt extends Config {
    int get();

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private int defaultValue;
        private IntSupplier defaultSupplier;
        private int min = Integer.MIN_VALUE;
        private int max = Integer.MAX_VALUE;
        private Integer valueForTrue;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(int defaultValue) {
            this.defaultValue = defaultValue;
            this.defaultSupplier = null;
            return this;
        }


        @NonNull
        public Builder defaultValue(@NonNull IntSupplier defaultValue) {
            this.defaultSupplier = defaultValue;
            return this;
        }


        @NonNull
        public Builder range(int min, int max) {
            if (min > max) {
                throw new IllegalArgumentException("range " + min + ".." + max);
            }
            this.min = min;
            this.max = max;
            return this;
        }


        @NonNull
        public Builder acceptBoolean(int valueForTrue) {
            this.valueForTrue = valueForTrue;
            return this;
        }


        @NonNull
        public ConfigInt build(@NonNull ConfigRegistry registry) {
            final IntSupplier supplier;
            if (defaultSupplier != null) {
                supplier = defaultSupplier;
            } else {
                requireInRange(defaultValue >= min && defaultValue <= max, defaultValue);
                final int value = defaultValue;
                supplier = () -> value;
            }
            final ConfigIntImpl config = new ConfigIntImpl(requireName(), supplier, min, max, valueForTrue, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
