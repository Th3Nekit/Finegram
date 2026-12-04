package org.telegram.utils.server.config;

import androidx.annotation.NonNull;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;


public interface ConfigTime extends Config {
    long get(@NonNull TimeUnit timeUnit);

    default long getMillis() {
        return get(TimeUnit.MILLISECONDS);
    }

    default long getSeconds() {
        return get(TimeUnit.SECONDS);
    }

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private long defaultValue;
        private LongSupplier defaultSupplier;
        private long min = 0;
        private long max = Long.MAX_VALUE;
        private TimeUnit unit;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(long defaultValue) {
            this.defaultValue = defaultValue;
            this.defaultSupplier = null;
            return this;
        }


        @NonNull
        public Builder defaultValue(@NonNull LongSupplier defaultValue) {
            this.defaultSupplier = defaultValue;
            return this;
        }


        @NonNull
        public Builder unit(@NonNull TimeUnit unit) {
            this.unit = unit;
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
        private LongSupplier supplier() {
            if (defaultSupplier != null) {
                return defaultSupplier;
            }
            final long value = defaultValue;
            return () -> value;
        }


        @NonNull
        public ConfigTime build(@NonNull ConfigRegistry registry) {
            if (defaultSupplier == null) {
                requireInRange(defaultValue >= min && defaultValue <= max, defaultValue);
            }
            if (unit == null) {
                throw new IllegalStateException("ConfigTime " + requireName() + " without a unit");
            }
            final ConfigTimeImpl config = new ConfigTimeImpl(requireName(), supplier(), min, max, unit, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
