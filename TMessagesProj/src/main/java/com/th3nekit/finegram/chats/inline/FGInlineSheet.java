/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.inline;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public final class FGInlineSheet {

    private static final class Row {
        final String label;
        final String value;

        Row(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    private FGInlineSheet() {
    }

    public static void show(BaseFragment fragment, FGInlineHighlights.Match match) {
        if (fragment == null || fragment.getParentActivity() == null || match == null) {
            return;
        }
        List<Row> rows = buildRows(match);
        if (rows.isEmpty()) {
            return;
        }
        Context context = fragment.getParentActivity();
        Theme.ResourcesProvider provider = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(context, false, provider);
        sheet.setBackgroundColor(FGM3Expressive.canvas(provider));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(18));

        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        hero.setBackground(Theme.createRoundRectDrawable(dp(24), FGM3Expressive.accentContainer(provider)));

        TextView subtitle = new TextView(context);
        subtitle.setText(getString(match.type == FGInlineHighlights.TYPE_PRICE ? R.string.FG_Inline_PriceTitle
                : match.type == FGInlineHighlights.TYPE_TIME ? R.string.FG_Inline_TimeTitle
                : R.string.FG_Inline_UnitTitle));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        subtitle.setTypeface(AndroidUtilities.bold());
        final int heroText = FGM3Expressive.isExpressiveListsEnabled() ? FGM3Expressive.onPrimaryContainer(provider)
                : Theme.getColor(Theme.key_dialogTextBlack, provider);
        subtitle.setTextColor(FGM3Expressive.isExpressiveListsEnabled() ? heroText : FGM3Expressive.primary(provider));
        hero.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView rawView = new TextView(context);
        rawView.setText(match.raw);
        rawView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        rawView.setTypeface(AndroidUtilities.bold());
        rawView.setTextColor(heroText);
        hero.addView(rawView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        TextView dateView = new TextView(context);
        if (match.type == FGInlineHighlights.TYPE_PRICE) {
            dateView.setText(ratesDate());
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            dateView.setTextColor(Theme.multAlpha(heroText, 0.7f));
            hero.addView(dateView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        }

        root.addView(hero, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        List<TextView> values = new ArrayList<>();
        int count = rows.size();
        for (int i = 0; i < count; i++) {
            Row r = rows.get(i);
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(18), dp(14), dp(18), dp(14));
            float[] radii = FGM3Expressive.segmentRadii(i == 0, i == count - 1);
            item.setBackground(FGM3Expressive.roundedSelector(radii, FGM3Expressive.container(provider), FGM3Expressive.ripple(provider, false)));

            TextView lbl = new TextView(context);
            lbl.setText(r.label);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            lbl.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, provider));
            item.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView val = new TextView(context);
            val.setText(r.value);
            values.add(val);
            val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            val.setTypeface(AndroidUtilities.bold());
            val.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
            item.addView(val, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 12, 0, 0, 0));

            item.setOnClickListener(v -> {
                AndroidUtilities.addToClipboard(val.getText());
                sheet.dismiss();
                BulletinFactory.of(fragment).createCopyBulletin(getString(R.string.TextCopied)).show();
            });
            root.addView(item, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, i == 0 || !FGM3Expressive.isExpressiveListsEnabled() ? 0 : 3, 0, 0));
        }

        if (match.type == FGInlineHighlights.TYPE_PRICE) {
            FGInlineRates.setListener(() -> {
                List<Row> updated = buildRows(match);
                for (int i = 0; i < Math.min(updated.size(), values.size()); i++) {
                    values.get(i).setText(updated.get(i).value);
                }
                dateView.setText(ratesDate());
            });
            sheet.setOnHideListener(d -> FGInlineRates.setListener(null));
        }

        sheet.setCustomView(root);
        sheet.show();
    }

    private static String ratesDate() {
        if (FGInlineRates.isRefreshing()) {
            return getString(R.string.FG_Inline_RatesRefreshing);
        }
        long updatedAt = FGInlineRates.updatedAt();
        return updatedAt > 0
                ? LocaleController.formatString(R.string.FG_Inline_RatesUpdated, LocaleController.formatDateTime(updatedAt / 1000, true))
                : getString(R.string.FG_Inline_RatesApproximate);
    }

    private static List<Row> buildRows(FGInlineHighlights.Match m) {
        List<Row> out = new ArrayList<>();
        if (m.type == FGInlineHighlights.TYPE_PRICE) {
            String[] targets = {"RUB", "USD", "EUR", "KZT", "UAH", "GBP", "TRY"};
            for (String code : targets) {
                if (code.equals(m.code)) continue;
                double converted = FGInlineRates.convert(m.value, m.code, code);
                if (Double.isFinite(converted)) {
                    out.add(new Row(code, formatMoney(converted, code)));
                }
            }
        } else if (m.type == FGInlineHighlights.TYPE_TIME) {
            int utcTotal = ((m.hour * 60 + m.minute) - m.tzOffsetMinutes) % 1440;
            if (utcTotal < 0) utcTotal += 1440;
            int localOff = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
            out.add(new Row(getString(R.string.FG_Inline_LocalTime), formatClock(utcTotal + localOff)));
            if (m.tzOffsetMinutes != 0) {
                out.add(new Row("UTC", formatClock(utcTotal)));
            }
            if (m.tzOffsetMinutes != 180 && localOff != 180) {
                out.add(new Row("MSK (UTC+3)", formatClock(utcTotal + 180)));
            }
            if (m.tzOffsetMinutes != 60 && localOff != 60) {
                out.add(new Row("CET (UTC+1)", formatClock(utcTotal + 60)));
            }
            if (m.tzOffsetMinutes != -300 && localOff != -300) {
                out.add(new Row("EST (UTC-5)", formatClock(utcTotal - 300)));
            }
        } else if (m.type == FGInlineHighlights.TYPE_UNIT) {
            double v = m.value;
            switch (m.code) {
                case "mm" -> {
                    out.add(new Row("cm", fmt(v / 10.0) + " cm"));
                    out.add(new Row("in", fmt(v / 25.4) + " in"));
                }
                case "cm" -> {
                    out.add(new Row("m", fmt(v / 100.0) + " m"));
                    out.add(new Row("in", fmt(v / 2.54) + " in"));
                    out.add(new Row("ft", fmt(v / 30.48) + " ft"));
                }
                case "km" -> {
                    out.add(new Row("mi", fmt(v * 0.621371) + " mi"));
                    out.add(new Row("m", fmt(v * 1000.0) + " m"));
                }
                case "in" -> {
                    out.add(new Row("cm", fmt(v * 2.54) + " cm"));
                    out.add(new Row("mm", fmt(v * 25.4) + " mm"));
                }
                case "ft" -> {
                    out.add(new Row("m", fmt(v * 0.3048) + " m"));
                    out.add(new Row("cm", fmt(v * 30.48) + " cm"));
                }
                case "yd" -> {
                    out.add(new Row("m", fmt(v * 0.9144) + " m"));
                    out.add(new Row("ft", fmt(v * 3.0) + " ft"));
                }
                case "mi" -> {
                    out.add(new Row("km", fmt(v * 1.60934) + " km"));
                    out.add(new Row("m", fmt(v * 1609.34) + " m"));
                }
                case "mg" -> {
                    out.add(new Row("g", fmt(v / 1000.0) + " g"));
                    out.add(new Row("oz", fmt(v / 28349.5) + " oz"));
                }
                case "kg" -> {
                    out.add(new Row("lb", fmt(v * 2.20462) + " lb"));
                    out.add(new Row("oz", fmt(v * 35.274) + " oz"));
                    out.add(new Row("g", fmt(v * 1000.0) + " g"));
                }
                case "oz" -> {
                    out.add(new Row("g", fmt(v * 28.3495) + " g"));
                    out.add(new Row("kg", fmt(v * 0.0283495) + " kg"));
                }
                case "lb" -> {
                    out.add(new Row("kg", fmt(v * 0.453592) + " kg"));
                    out.add(new Row("g", fmt(v * 453.592) + " g"));
                }
                case "ml" -> {
                    out.add(new Row("L", fmt(v / 1000.0) + " L"));
                    out.add(new Row("fl oz", fmt(v * 0.033814) + " fl oz"));
                }
                case "gal" -> {
                    out.add(new Row("L", fmt(v * 3.78541) + " L"));
                    out.add(new Row("ml", fmt(v * 3785.41) + " ml"));
                }
                case "floz" -> {
                    out.add(new Row("ml", fmt(v * 29.5735) + " ml"));
                    out.add(new Row("L", fmt(v * 0.0295735) + " L"));
                }
                case "C" -> {
                    out.add(new Row("°F", fmt(v * 9.0 / 5.0 + 32.0) + " °F"));
                    out.add(new Row("K", fmt(v + 273.15) + " K"));
                }
                case "F" -> {
                    out.add(new Row("°C", fmt((v - 32.0) * 5.0 / 9.0) + " °C"));
                    out.add(new Row("K", fmt((v - 32.0) * 5.0 / 9.0 + 273.15) + " K"));
                }
                case "K" -> {
                    out.add(new Row("°C", fmt(v - 273.15) + " °C"));
                    out.add(new Row("°F", fmt((v - 273.15) * 9.0 / 5.0 + 32.0) + " °F"));
                }
                case "kmh" -> {
                    out.add(new Row("mph", fmt(v * 0.621371) + " mph"));
                    out.add(new Row("m/s", fmt(v / 3.6) + " m/s"));
                }
                case "mph" -> {
                    out.add(new Row("km/h", fmt(v * 1.60934) + " km/h"));
                    out.add(new Row("m/s", fmt(v * 0.44704) + " m/s"));
                }
                case "ms" -> {
                    out.add(new Row("km/h", fmt(v * 3.6) + " km/h"));
                    out.add(new Row("mph", fmt(v * 2.23694) + " mph"));
                }
                case "KB" -> {
                    out.add(new Row("MB", fmt(v / 1024.0) + " MB"));
                    out.add(new Row("B", fmt(v * 1024.0) + " B"));
                }
                case "MB" -> {
                    out.add(new Row("GB", fmt(v / 1024.0) + " GB"));
                    out.add(new Row("KB", fmt(v * 1024.0) + " KB"));
                }
                case "GB" -> {
                    out.add(new Row("MB", fmt(v * 1024.0) + " MB"));
                    out.add(new Row("TB", fmt(v / 1024.0) + " TB"));
                }
                case "TB" -> {
                    out.add(new Row("GB", fmt(v * 1024.0) + " GB"));
                    out.add(new Row("MB", fmt(v * 1048576.0) + " MB"));
                }
            }
        }
        return out;
    }

    private static String formatClock(int minutes) {
        int dayShift = 0;
        int m = minutes;
        while (m < 0) {
            m += 1440;
            dayShift--;
        }
        while (m >= 1440) {
            m -= 1440;
            dayShift++;
        }
        String base = String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
        if (dayShift > 0) return base + " (+1d)";
        if (dayShift < 0) return base + " (-1d)";
        return base;
    }

    private static String formatMoney(double val, String code) {
        String sym = switch (code) {
            case "USD" -> "$";
            case "EUR" -> "€";
            case "RUB" -> "₽";
            case "GBP" -> "£";
            case "UAH" -> "₴";
            case "KZT" -> "₸";
            case "TRY" -> "₺";
            default -> code + " ";
        };
        String num = val >= 100 ? new DecimalFormat("#,##0").format(val) : isSmall(val) ? small(val) : new DecimalFormat("#,##0.00").format(val);
        return code.equals("USD") || code.equals("EUR") || code.equals("GBP") ? sym + num : num + " " + sym;
    }

    private static boolean isSmall(double val) {
        return val != 0 && Math.abs(val) < 0.1;
    }

    private static String small(double val) {
        return new DecimalFormat("0.############").format(new BigDecimal(val).round(new MathContext(2, RoundingMode.HALF_UP)));
    }

    private static String fmt(double val) {
        if (isSmall(val)) {
            return small(val);
        }
        if (Math.abs(val) >= 100) {
            return new DecimalFormat("#,##0.#").format(val);
        }
        return new DecimalFormat("#,##0.##").format(val);
    }
}
