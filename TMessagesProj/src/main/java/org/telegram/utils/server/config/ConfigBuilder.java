package org.telegram.utils.server.config;

import androidx.annotation.NonNull;


public abstract class ConfigBuilder<B extends ConfigBuilder<B>> {
    private String name;
    private AbsentPolicy absentPolicy = AbsentPolicy.KEEP;
    private String storageKey;

    ConfigBuilder() {
    }


    @NonNull
    public final B name(@NonNull String name) {
        this.name = name;
        return self();
    }


    @NonNull
    public final B storageKey(@NonNull String storageKey) {
        this.storageKey = storageKey;
        return self();
    }


    @NonNull
    public final B ifAbsent(@NonNull AbsentPolicy absentPolicy) {
        this.absentPolicy = absentPolicy;
        return self();
    }

    @NonNull
    final String requireName() {
        if (name == null || name.isEmpty()) {
            throw new IllegalStateException("Config key without a name");
        }
        return name;
    }

    final void requireInRange(boolean inRange, Object defaultValue) {
        if (!inRange) {
            throw new IllegalStateException("Config key " + requireName() + ": default " + defaultValue + " is outside its range");
        }
    }

    @NonNull
    final AbsentPolicy absentPolicy() {
        return absentPolicy;
    }

    final void register(@NonNull ConfigRegistry registry, @NonNull ConfigEntry entry) {
        if (storageKey != null && !storageKey.isEmpty()) {
            entry.setStorageKey(storageKey);
        }
        registry.register(entry);
    }

    @SuppressWarnings("unchecked")
    private B self() {
        return (B) this;
    }
}
