/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Some ideas come from re:extera (GPL-3.0, Copyright the re:extera authors, https://github.com/fossSquad/re-extera).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.List;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;

public final class FGEditHistory {

    private static final String NAME = "fg_edits.db";
    private static final int VERSION = 2;
    private static final String TABLE = "edits";

    private static final int PER_MESSAGE = 20;

    private static Helper helper;

    private FGEditHistory() {
    }

    public static final class Version {
        public final String text;
        public final long at;

        Version(String text, long at) {
            this.text = text;
            this.at = at;
        }
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) {
            super(context, NAME, null, VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                    + "owner_id INTEGER NOT NULL DEFAULT 0,"
                    + "dialog_id INTEGER NOT NULL,"
                    + "message_id INTEGER NOT NULL,"
                    + "at INTEGER NOT NULL,"
                    + "text TEXT NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS edits_msg ON " + TABLE + " (dialog_id, message_id)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN owner_id INTEGER NOT NULL DEFAULT 0");
            }
        }
    }

    private static synchronized SQLiteDatabase db() {
        if (helper == null) {
            helper = new Helper(ApplicationLoader.applicationContext);
        }
        return helper.getWritableDatabase();
    }

    private static long owner(int account) {
        return org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
    }

    public static void remember(int account, long dialogId, int messageId, CharSequence previous, int date) {
        if (!FinegramPrivacyConfig.INSTANCE.getKeepEdits()) {
            return;
        }
        if (previous == null || previous.length() == 0) {
            return;
        }
        final String text = previous.toString();
        final long owner = owner(account);
        final long at = date > 0 ? date * 1000L : System.currentTimeMillis();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final SQLiteDatabase db = db();
                try (Cursor c = db.rawQuery("SELECT text FROM " + TABLE
                        + " WHERE owner_id IN (0, ?) AND dialog_id = ? AND message_id = ? ORDER BY at DESC LIMIT 1",
                        new String[]{String.valueOf(owner), String.valueOf(dialogId), String.valueOf(messageId)})) {
                    if (c.moveToFirst() && text.equals(c.getString(0))) {
                        return;
                    }
                }
                final ContentValues values = new ContentValues();
                values.put("owner_id", owner);
                values.put("dialog_id", dialogId);
                values.put("message_id", messageId);
                values.put("at", at);
                values.put("text", text);
                db.insert(TABLE, null, values);
                db.execSQL("DELETE FROM " + TABLE + " WHERE owner_id IN (0, ?) AND dialog_id = ? AND message_id = ?"
                                + " AND rowid NOT IN (SELECT rowid FROM " + TABLE
                                + " WHERE owner_id IN (0, ?) AND dialog_id = ? AND message_id = ? ORDER BY at DESC LIMIT ?)",
                        new Object[]{owner, dialogId, messageId, owner, dialogId, messageId, PER_MESSAGE});
            } catch (Throwable e) {
                FinegramLogger.e("FGEdits", () -> "не смог запомнить правку " + messageId, e);
            }
        });
    }

    public static void rememberEdits(int account, org.telegram.messenger.MessagesStorage storage,
                                     androidx.collection.LongSparseArray<java.util.ArrayList<org.telegram.messenger.MessageObject>> edits) {
        if (!FinegramPrivacyConfig.INSTANCE.getKeepEdits() || storage == null || edits == null || edits.size() == 0) {
            return;
        }
        final ArrayList<long[]> keys = new ArrayList<>();
        final ArrayList<String> texts = new ArrayList<>();
        for (int b = 0; b < edits.size(); b++) {
            final long dialogId = edits.keyAt(b);
            final ArrayList<org.telegram.messenger.MessageObject> list = edits.valueAt(b);
            if (list == null) {
                continue;
            }
            for (int a = 0; a < list.size(); a++) {
                final org.telegram.messenger.MessageObject object = list.get(a);
                if (object == null || object.messageOwner == null || object.getId() <= 0) {
                    continue;
                }
                keys.add(new long[]{dialogId, object.getId()});
                texts.add(object.messageOwner.message);
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        storage.getStorageQueue().postRunnable(() -> {
            for (int i = 0; i < keys.size(); i++) {
                try {
                    final long dialogId = keys.get(i)[0];
                    final int messageId = (int) keys.get(i)[1];
                    final org.telegram.tgnet.TLRPC.Message old = storage.getMessageOnQueue(dialogId, messageId);
                    if (old == null || android.text.TextUtils.equals(old.message, texts.get(i))) {
                        continue;
                    }
                    remember(account, dialogId, messageId, old.message, old.edit_date != 0 ? old.edit_date : old.date);
                } catch (Throwable e) {
                    FinegramLogger.e("FGEdits", () -> "не смог прочитать прежний текст", e);
                }
            }
        });
    }

    public static boolean has(int account, long dialogId, int messageId) {
        try (Cursor c = db().rawQuery("SELECT 1 FROM " + TABLE + " WHERE owner_id IN (0, ?) AND dialog_id = ? AND message_id = ? LIMIT 1",
                new String[]{String.valueOf(owner(account)), String.valueOf(dialogId), String.valueOf(messageId)})) {
            return c.moveToFirst();
        } catch (Throwable e) {
            return false;
        }
    }

    public static List<Version> of(int account, long dialogId, int messageId) {
        final List<Version> out = new ArrayList<>();
        try (Cursor c = db().query(TABLE, new String[]{"text", "at"},
                "owner_id IN (0, ?) AND dialog_id = ? AND message_id = ?",
                new String[]{String.valueOf(owner(account)), String.valueOf(dialogId), String.valueOf(messageId)},
                null, null, "at ASC")) {
            while (c.moveToNext()) {
                out.add(new Version(c.getString(0), c.getLong(1)));
            }
        } catch (Throwable e) {
            FinegramLogger.e("FGEdits", () -> "не смог прочитать историю " + messageId, e);
        }
        return out;
    }

    public static void clear() {
        Utilities.globalQueue.postRunnable(() -> {
            try {
                db().delete(TABLE, null, null);
            } catch (Throwable e) {
                FinegramLogger.e("FGEdits", () -> "не смог очистить историю", e);
            }
        });
    }
}
