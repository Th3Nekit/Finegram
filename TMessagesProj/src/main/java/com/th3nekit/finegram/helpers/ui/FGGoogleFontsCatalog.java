/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.helpers.FGNetwork;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FGGoogleFontsCatalog {

    public static final int CAT_ALL = 0;
    public static final int CAT_SANS = 1;
    public static final int CAT_SERIF = 2;
    public static final int CAT_DISPLAY = 3;
    public static final int CAT_MONO = 4;
    public static final int CAT_HAND = 5;

    private static final String TTF_UA = "Mozilla/5.0 (Linux; U; Android 4.1.1; en-us) AppleWebKit/534.30 (KHTML, like Gecko) Version/4.0 Mobile Safari/534.30";
    private static final Pattern URL_PATTERN = Pattern.compile("url\\((https://[^)'\"]+\\.(?:ttf|otf)(?:[^)'\"]*)?)\\)");

    public static final class Entry {
        public final String family;
        public final int category;
        public final String tag;

        Entry(String family, int category, String tag) {
            this.family = family;
            this.category = category;
            this.tag = tag;
        }
    }

    private static final Entry[] CATALOG = new Entry[]{
            new Entry("Inter", CAT_SANS, "Sans"),
            new Entry("Manrope", CAT_SANS, "Sans"),
            new Entry("Onest", CAT_SANS, "Sans"),
            new Entry("Rubik", CAT_SANS, "Sans"),
            new Entry("Nunito", CAT_SANS, "Sans"),
            new Entry("Plus Jakarta Sans", CAT_SANS, "Sans"),
            new Entry("Outfit", CAT_SANS, "Sans"),
            new Entry("Montserrat", CAT_SANS, "Sans"),
            new Entry("Open Sans", CAT_SANS, "Sans"),
            new Entry("Roboto Flex", CAT_SANS, "Sans"),
            new Entry("PT Sans", CAT_SANS, "Sans"),
            new Entry("IBM Plex Sans", CAT_SANS, "Sans"),
            new Entry("Ubuntu", CAT_SANS, "Sans"),
            new Entry("DM Sans", CAT_SANS, "Sans"),
            new Entry("Urbanist", CAT_SANS, "Sans"),
            new Entry("Lexend", CAT_SANS, "Sans"),
            new Entry("Poppins", CAT_SANS, "Sans"),
            new Entry("Mulish", CAT_SANS, "Sans"),
            new Entry("Quicksand", CAT_SANS, "Sans"),
            new Entry("Exo 2", CAT_SANS, "Sans"),
            new Entry("Raleway", CAT_SANS, "Sans"),
            new Entry("Work Sans", CAT_SANS, "Sans"),
            new Entry("Source Sans 3", CAT_SANS, "Sans"),
            new Entry("Noto Sans", CAT_SANS, "Sans"),
            new Entry("Space Grotesk", CAT_DISPLAY, "Display"),
            new Entry("Comfortaa", CAT_DISPLAY, "Display"),
            new Entry("Oswald", CAT_DISPLAY, "Display"),
            new Entry("Unbounded", CAT_DISPLAY, "Display"),
            new Entry("Merriweather", CAT_SERIF, "Serif"),
            new Entry("Playfair Display", CAT_SERIF, "Serif"),
            new Entry("Lora", CAT_SERIF, "Serif"),
            new Entry("PT Serif", CAT_SERIF, "Serif"),
            new Entry("Bitter", CAT_SERIF, "Serif"),
            new Entry("Cormorant Garamond", CAT_SERIF, "Serif"),
            new Entry("JetBrains Mono", CAT_MONO, "Mono"),
            new Entry("Fira Code", CAT_MONO, "Mono"),
            new Entry("IBM Plex Mono", CAT_MONO, "Mono"),
            new Entry("Roboto Mono", CAT_MONO, "Mono"),
            new Entry("Anonymous Pro", CAT_MONO, "Mono"),
            new Entry("Caveat", CAT_HAND, "Handwriting"),
            new Entry("Pacifico", CAT_HAND, "Handwriting"),
            new Entry("Bad Script", CAT_HAND, "Handwriting")
    };

    private FGGoogleFontsCatalog() {
    }

    public static void showPicker(BaseFragment fragment, Runnable onInstalled) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        Context context = fragment.getParentActivity();
        Theme.ResourcesProvider provider = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(context, true, provider);
        sheet.setBackgroundColor(FGM3Expressive.canvas(provider));

        LinearLayout root = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int w = MeasureSpec.getSize(widthMeasureSpec);
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), heightMeasureSpec);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(8), 0, dp(12));

        TextView title = new TextView(context);
        title.setText(getString(R.string.FG_GoogleFonts_Title));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
        title.setPadding(dp(20), dp(8), dp(20), dp(10));
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        FrameLayout searchBox = new FrameLayout(context);
        searchBox.setBackground(Theme.createRoundRectDrawable(dp(FGM3Expressive.isExpressiveListsEnabled() ? 18 : 12), FGM3Expressive.tileColor(provider)));
        EditTextBoldCursor search = new EditTextBoldCursor(context);
        search.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        search.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
        search.setHintText(getString(R.string.FG_GoogleFonts_SearchHint));
        search.setHintColor(Theme.getColor(Theme.key_dialogTextHint, provider));
        search.setCursorColor(FGM3Expressive.primary(provider));
        search.setCursorSize(dp(18));
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(null);
        searchBox.addView(search, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 16, 10, 16, 10));
        root.addView(searchBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 10));

        final int[] selectedCat = {CAT_ALL};
        final List<Entry> filtered = new ArrayList<>();
        final String[] queryHolder = {""};

        HorizontalScrollView chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(dp(16), 0, dp(16), dp(8));
        int[] catIds = {CAT_ALL, CAT_SANS, CAT_SERIF, CAT_DISPLAY, CAT_MONO, CAT_HAND};
        String[] catLabels = {
                getString(R.string.FG_GoogleFonts_All),
                "Sans", "Serif", "Display", "Mono", "Hand"
        };
        TextView[] chipViews = new TextView[catIds.length];

        RecyclerListView list = new RecyclerListView(context);
        list.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        list.setPadding(dp(14), dp(4), dp(14), dp(8));
        list.setClipToPadding(false);

        final Runnable[] refreshRef = new Runnable[1];

        RecyclerView.Adapter<RecyclerView.ViewHolder> adapter = new RecyclerView.Adapter<>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout card = new LinearLayout(context) {
                    @Override
                    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                        int w = MeasureSpec.getSize(widthMeasureSpec);
                        super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), heightMeasureSpec);
                    }
                };
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(16), dp(14), dp(16), dp(14));
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = FGM3Expressive.isExpressiveListsEnabled() ? dp(3) : 0;
                card.setLayoutParams(lp);

                TextView name = new TextView(context);
                name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                name.setTypeface(AndroidUtilities.bold());
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
                card.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView badge = new TextView(context);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
                badge.setTypeface(AndroidUtilities.bold());
                badge.setPadding(dp(10), dp(4), dp(10), dp(4));
                card.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 10, 0, 0, 0));

                return new RecyclerListView.Holder(card);
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                LinearLayout card = (LinearLayout) holder.itemView;
                TextView name = (TextView) card.getChildAt(0);
                TextView badge = (TextView) card.getChildAt(1);
                boolean customRow = position >= filtered.size();
                String family = customRow ? queryHolder[0].trim() : filtered.get(position).family;
                String tag = customRow ? "Google Fonts" : filtered.get(position).tag;
                boolean active = family.equalsIgnoreCase(FGCustomFont.getName());
                name.setText(customRow ? LocaleController.formatString(R.string.FG_GoogleFonts_InstallCustom, family) : family);
                badge.setText(active ? getString(R.string.FG_GoogleFonts_Active) : tag);
                int totalCount = getItemCount();
                int fill = active ? FGM3Expressive.accentContainer(provider) : FGM3Expressive.container(provider);
                float[] radii = FGM3Expressive.segmentRadii(position == 0, position == totalCount - 1);
                card.setBackground(FGM3Expressive.roundedSelector(radii, fill, FGM3Expressive.ripple(provider, false)));
                if (FGM3Expressive.isExpressiveListsEnabled()) {
                    badge.setTextColor(active ? FGM3Expressive.onPrimary(provider) : FGM3Expressive.onPrimaryContainer(provider));
                    badge.setBackground(Theme.createRoundRectDrawable(dp(99), active ? FGM3Expressive.primary(provider) : FGM3Expressive.primaryContainer(provider)));
                } else {
                    badge.setTextColor(active ? FGM3Expressive.primary(provider) : Theme.getColor(Theme.key_dialogTextGray3, provider));
                    badge.setBackground(null);
                }
            }

            @Override
            public int getItemCount() {
                int extra = (!queryHolder[0].trim().isEmpty() && filtered.isEmpty()) ? 1 : 0;
                return filtered.size() + extra;
            }
        };

        Runnable updateChips = () -> {
            for (int i = 0; i < chipViews.length; i++) {
                boolean on = catIds[i] == selectedCat[0];
                chipViews[i].setTextColor(on ? FGM3Expressive.onPrimary(provider) : Theme.getColor(Theme.key_dialogTextBlack, provider));
                chipViews[i].setBackground(FGM3Expressive.pillSelector(
                        on ? FGM3Expressive.primary(provider) : FGM3Expressive.tileColor(provider),
                        FGM3Expressive.ripple(provider, on), 99f));
            }
        };

        refreshRef[0] = () -> {
            filtered.clear();
            String q = queryHolder[0].trim().toLowerCase(Locale.US);
            for (Entry e : CATALOG) {
                if (selectedCat[0] != CAT_ALL && e.category != selectedCat[0]) {
                    continue;
                }
                if (!q.isEmpty() && !e.family.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                filtered.add(e);
            }
            adapter.notifyDataSetChanged();
        };

        for (int i = 0; i < catIds.length; i++) {
            final int cat = catIds[i];
            TextView chip = new TextView(context);
            chip.setText(catLabels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setOnClickListener(v -> {
                selectedCat[0] = cat;
                updateChips.run();
                refreshRef[0].run();
            });
            chipViews[i] = chip;
            chipsRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, i == 0 ? 0 : 8, 0, 0, 0));
        }
        updateChips.run();
        chipsScroll.addView(chipsRow);
        root.addView(chipsScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        list.setAdapter(adapter);
        list.setOnItemClickListener((view, position) -> {
            String family = position >= filtered.size() ? queryHolder[0].trim() : filtered.get(position).family;
            if (TextUtils.isEmpty(family)) {
                return;
            }
            downloadAndInstall(fragment, sheet, family, onInstalled);
        });
        root.addView(list, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 380));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                queryHolder[0] = s != null ? s.toString() : "";
                refreshRef[0].run();
            }
        });

        refreshRef[0].run();
        sheet.setCustomView(root);
        sheet.show();
    }

    private static void downloadAndInstall(BaseFragment fragment, BottomSheet sheet, String family, Runnable onInstalled) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog progress = new AlertDialog(fragment.getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();

        FGNetwork.execute(() -> {
            List<File> downloaded = new ArrayList<>();
            File tmpDir = new File(ApplicationLoader.applicationContext.getCacheDir(), "fg_gfonts");
            if (!tmpDir.isDirectory()) {
                tmpDir.mkdirs();
            }
            int result = FGCustomFont.RESULT_INVALID;
            try {
                List<String> urls = fetchFontUrls(family);
                if (urls.isEmpty()) {
                    urls = fetchSimpleFontUrls(family);
                }
                int idx = 0;
                for (String fontUrl : urls) {
                    if (idx >= 8) break;
                    File out = new File(tmpDir, "gf_" + System.currentTimeMillis() + "_" + (idx++) + ".ttf");
                    if (downloadToFile(fontUrl, out)) {
                        downloaded.add(out);
                    }
                }
                if (!downloaded.isEmpty()) {
                    result = FGCustomFont.importFiles(downloaded, family, true);
                }
            } catch (Throwable e) {
                FinegramLogger.e(e);
            } finally {
                for (File f : downloaded) {
                    if (f.exists()) f.delete();
                }
            }
            final int finalResult = result;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    progress.dismiss();
                } catch (Throwable ignored) {
                }
                if (finalResult == FGCustomFont.RESULT_OK) {
                    sheet.dismiss();
                    if (onInstalled != null) {
                        onInstalled.run();
                    }
                } else {
                    BulletinFactory.of(fragment).createErrorBulletin(getString(R.string.FG_GoogleFonts_Error)).show();
                }
            });
        });
    }

    private static List<String> fetchFontUrls(String family) throws Exception {
        String encoded = URLEncoder.encode(family, "UTF-8").replace("+", "%20");
        String cssUrl = "https://fonts.googleapis.com/css2?family=" + encoded + ":ital,wght@0,400;0,500;0,700;1,400;1,700&display=swap";
        return extractUrlsFromCss(cssUrl);
    }

    private static List<String> fetchSimpleFontUrls(String family) throws Exception {
        String encoded = URLEncoder.encode(family, "UTF-8").replace("+", "%20");
        String cssUrl = "https://fonts.googleapis.com/css2?family=" + encoded + "&display=swap";
        return extractUrlsFromCss(cssUrl);
    }

    private static List<String> extractUrlsFromCss(String cssUrl) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(cssUrl).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", TTF_UA);
        conn.setRequestProperty("Accept", "text/css,*/*;q=0.1");
        try {
            if (conn.getResponseCode() != 200) {
                return new ArrayList<>();
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            Set<String> urls = new LinkedHashSet<>();
            Matcher m = URL_PATTERN.matcher(sb.toString());
            while (m.find()) {
                urls.add(m.group(1));
            }
            return new ArrayList<>(urls);
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadToFile(String url, File dest) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", TTF_UA);
            if (conn.getResponseCode() != 200) {
                return false;
            }
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[32 * 1024];
                int read;
                long total = 0;
                while ((read = in.read(buf)) > 0) {
                    total += read;
                    if (total > 20L * 1024 * 1024) {
                        return false;
                    }
                    out.write(buf, 0, read);
                }
                return total > 1024;
            }
        } catch (Throwable e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
