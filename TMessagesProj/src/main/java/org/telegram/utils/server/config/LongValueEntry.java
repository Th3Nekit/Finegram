package org.telegram.utils.server.config;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.telegram.messenger.FileLog;
import org.telegram.tlgen.*;

import java.util.function.LongSupplier;

abstract class LongValueEntry extends ConfigEntry {
    private static final double LONG_LIMIT = 9.223372036854775807E18;

    private final LongSupplier defaultValue;
    private final long min;
    private final long max;
    private final AbsentPolicy absentPolicy;
    private volatile boolean hasValue;
    private volatile long value;

    LongValueEntry(@NonNull String key, @NonNull LongSupplier defaultValue, long min, long max, @NonNull AbsentPolicy absentPolicy) {
        super(key);
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.absentPolicy = absentPolicy;
    }

    private long clamp(long v) {
        return Math.max(min, Math.min(max, v));
    }

    final long value() {
        return hasValue ? value : clamp(defaultValue.getAsLong());
    }

    @Override
    final boolean apply(@NonNull SharedPreferences.Editor editor, @NonNull TLGen_JSONValue json) {
        if (!(json instanceof TLGen_JSONValue_jsonNumber)) {
            return false;
        }
        final double number = ((TLGen_JSONValue_jsonNumber) json).value;
        if (number != Math.rint(number) || number < -LONG_LIMIT || number >= LONG_LIMIT) {
            return false;
        }
        final long newValue = clamp((long) number);
        if (newValue == value()) {
            return false;
        }
        value = newValue;
        hasValue = true;
        editor.putLong(storageKey(), newValue);
        return true;
    }

    @Override
    final boolean applyAbsent(@NonNull SharedPreferences.Editor editor) {
        if (absentPolicy != AbsentPolicy.RESET_TO_DEFAULT || !hasValue) {
            return false;
        }
        final long before = value;
        hasValue = false;
        editor.remove(storageKey());
        return before != value();
    }

    @Override
    final void load(@NonNull SharedPreferences preferences) {
        try {
            if (preferences.contains(storageKey())) {
                value = clamp(preferences.getLong(storageKey(), 0));
                hasValue = true;
            } else {
                hasValue = false;
            }
        } catch (ClassCastException e) {
            FileLog.e(e);
            hasValue = false;
        }
    }
}
