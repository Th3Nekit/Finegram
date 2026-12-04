package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public interface ConfigFloat extends Config {
    float get();

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private float defaultValue;
        private float min = -Float.MAX_VALUE;
        private float max = Float.MAX_VALUE;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(float defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }


        @NonNull
        public Builder range(float min, float max) {
            if (!(min <= max)) {
                throw new IllegalArgumentException("range " + min + ".." + max);
            }
            this.min = min;
            this.max = max;
            return this;
        }


        @NonNull
        public ConfigFloat build(@NonNull ConfigRegistry registry) {
            requireInRange(defaultValue >= min && defaultValue <= max, defaultValue);
            final ConfigFloatImpl config = new ConfigFloatImpl(requireName(), defaultValue, min, max, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
