/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers;

import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;

import com.th3nekit.finegram.core.FinegramLogger;

public class UserHelper {

    private static final String JSON_FILE = "id_date.json";
    private static final ArrayList<ProfileDateData> profileDateDataList = new ArrayList<>();

    private static void loadData() {
        try {
            InputStream in = ApplicationLoader.applicationContext.getAssets().open(JSON_FILE);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[10240];
            int c;
            while ((c = in.read(buffer)) != -1) {
                bos.write(buffer, 0, c);
            }
            bos.close();
            in.close();
            String json = bos.toString("UTF-8");
            JSONObject object = new JSONObject(json);
            JSONArray data = object.getJSONArray("data");
            profileDateDataList.clear();
            for (int i = 0; i < data.length(); i++) {
                JSONObject o = data.getJSONObject(i);
                profileDateDataList.add(new ProfileDateData(o.getLong("id"), o.getLong("date")));
            }
        } catch (Exception e) {
            FinegramLogger.e(e);
        }
    }

    private static String formatCreationDate(String prefix, long timestamp) {
        String formattedDate = LocaleController.formatYearMont(timestamp / 1000L, true);

        return switch (prefix) {
            case "~" -> LocaleController.formatString(R.string.FG_RegistrationDateApproximately, formattedDate);
            case ">" -> LocaleController.formatString(R.string.FG_RegistrationDateNewer, formattedDate);
            case "<" -> LocaleController.formatString(R.string.FG_RegistrationDateOlder, formattedDate);
            default -> formattedDate;
        };
    }

    public static CharSequence getUserTime(long userId, String regDateFromTelegram) {
        TLRPC.User user = MessagesController.getInstance(UserConfig.selectedAccount).getUser(userId);
        String name = user != null ? ContactsController.formatName(user.first_name, user.last_name) : "";

        String formattedDateValue;

        if (regDateFromTelegram != null && !TextUtils.isEmpty(regDateFromTelegram)) {
            String shown;
            try {
                shown = org.telegram.ui.Cells.UserInfoCell.displayDate(regDateFromTelegram);
            } catch (Exception e) {
                shown = regDateFromTelegram;
            }
            formattedDateValue = shown;
        } else {
            formattedDateValue = calculateDateFromJson(userId);
        }

        return AndroidUtilities.replaceTags(
                LocaleController.formatString(
                        R.string.FG_RegistrationDate, name,
                        formattedDateValue
                )
        );
    }

    private static synchronized String calculateDateFromJson(long userId) {
        if (profileDateDataList.isEmpty()) {
            loadData();
        }

        if (profileDateDataList.isEmpty()) {
            return LocaleController.getString(R.string.FG_RegistrationDateFailed);
        }

        for (int i = 1; i < profileDateDataList.size(); i++) {
            ProfileDateData data1 = profileDateDataList.get(i - 1);
            ProfileDateData data2 = profileDateDataList.get(i);
            if (userId >= data1.id() && userId <= data2.id()) {
                long idx = userId - data1.id();
                long idxRange = data2.id() - data1.id();
                double t = (double) idx / idxRange;
                long date1 = data1.date();
                long date2 = data2.date();
                double date = (date1 + t * (date2 - date1)) * 1000.0;

                return formatCreationDate("~", Math.round(date));
            }
        }

        if (userId <= 1000000) {
            return formatCreationDate("=", 1380326400000L);
        }
        return formatCreationDate(">", profileDateDataList.get(profileDateDataList.size() - 1).date() * 1000L);
    }

    public record ProfileDateData(long id, long date) {
    }

    public static void addBirthdayEvent(Activity parentActivity, long userID) {
        TLRPC.UserFull userFull = MessagesController.getInstance(UserConfig.selectedAccount).getUserFull(userID);
        if (userFull != null && userFull.birthday != null) {
            try {
                Calendar cal = Calendar.getInstance();
                cal.set(Calendar.MONTH, userFull.birthday.month - 1);
                cal.set(Calendar.DAY_OF_MONTH, userFull.birthday.day);

                StringBuilder stringBuilder = new StringBuilder();
                stringBuilder.append("FREQ=YEARLY;WKST=MO;INTERVAL=1;BYMONTH=");
                stringBuilder.append(userFull.birthday.month);
                stringBuilder.append(";");
                stringBuilder.append("BYMONTHDAY=");
                stringBuilder.append(userFull.birthday.day);

                Intent intent = new Intent(Intent.ACTION_EDIT);
                intent.setType("vnd.android.cursor.item/event");
                intent.putExtra("beginTime", cal.getTimeInMillis());
                intent.putExtra("allDay", true);
                intent.putExtra("rrule", (CharSequence) stringBuilder);
                intent.putExtra("endTime", cal.getTimeInMillis() + 60 * 60 * 1000);
                intent.putExtra("title",  LocaleController.getString(R.string.ContactBirthday) + ": " + UserObject.getUserName(userFull.user));
                parentActivity.startActivity(intent);
            } catch (Exception ignored) {}
        }
    }

}