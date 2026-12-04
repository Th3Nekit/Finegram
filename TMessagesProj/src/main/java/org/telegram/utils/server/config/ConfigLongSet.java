package org.telegram.utils.server.config;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.Set;


public interface ConfigLongSet extends Config {
    @NonNull
    Set<Long> get();

    default boolean contains(long id) {
        return get().contains(id);
    }

    @NonNull
    static Builder builder() {
        return new Builder();
    }

    final class Builder extends ConfigBuilder<Builder> {
        private Set<Long> defaultValue = Collections.emptySet();

        private Builder() {
        }


        @NonNull
        public Builder defaultValue(@NonNull Set<Long> defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }


        @NonNull
        public ConfigLongSet build(@NonNull ConfigRegistry registry) {
            final ConfigLongSetImpl config = new ConfigLongSetImpl(requireName(), defaultValue, absentPolicy());
            register(registry, config);
            return config;
        }
    }
}
