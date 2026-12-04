package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public interface ConfigLong extends Config {
    long get();

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private long defaultValue;
        private long min = Long.MIN_VALUE;
        private long max = Long.MAX_VALUE;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(long defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }


        @NonNull
        public Builder range(long min, long max) {
            if (min > max) {
                throw new IllegalArgumentException("range " + min + ".." + max);
            }
            this.min = min;
            this.max = max;
            return this;
        }


        @NonNull
        public ConfigLong build(@NonNull ConfigRegistry registry) {
            requireInRange(defaultValue >= min && defaultValue <= max, defaultValue);
            final long value = defaultValue;
            final ConfigLongImpl config = new ConfigLongImpl(requireName(), () -> value, min, max, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
