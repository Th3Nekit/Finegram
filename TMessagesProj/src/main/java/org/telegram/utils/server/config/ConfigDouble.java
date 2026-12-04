package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public interface ConfigDouble extends Config {
    double get();

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private double defaultValue;
        private double min = -Double.MAX_VALUE;
        private double max = Double.MAX_VALUE;
        private double precision;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(double defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }


        @NonNull
        public Builder range(double min, double max) {
            if (!(min <= max)) {
                throw new IllegalArgumentException("range " + min + ".." + max);
            }
            this.min = min;
            this.max = max;
            return this;
        }


        @NonNull
        public Builder precision(double precision) {
            if (!(precision >= 0)) {
                throw new IllegalArgumentException("precision " + precision);
            }
            this.precision = precision;
            return this;
        }


        @NonNull
        public ConfigDouble build(@NonNull ConfigRegistry registry) {
            requireInRange(defaultValue >= min && defaultValue <= max, defaultValue);
            final ConfigDoubleImpl config = new ConfigDoubleImpl(requireName(), defaultValue, min, max, precision, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
