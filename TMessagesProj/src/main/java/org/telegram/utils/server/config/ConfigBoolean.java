package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public interface ConfigBoolean extends Config {
    boolean get();

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private boolean defaultValue;

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(boolean defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }


        @NonNull
        public ConfigBoolean build(@NonNull ConfigRegistry registry) {
            final ConfigBooleanImpl config = new ConfigBooleanImpl(requireName(), defaultValue, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
