/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */

package com.th3nekit.finegram.core.crash;

import android.app.Activity;
import android.os.Build;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.SharedConfig;
import com.th3nekit.finegram.helpers.FGFileSender;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Locale;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.core.configs.FinegramCameraConfig;
import com.th3nekit.finegram.core.helpers.FGResourcesHelper;
import com.th3nekit.finegram.plugins.FGPluginsController;
import com.th3nekit.finegram.plugins.FGSafeMode;
import com.th3nekit.finegram.preferences.CameraPreferencesEntry;

public class CrashLogs implements Thread.UncaughtExceptionHandler {

    @SuppressWarnings("unused")
    private static volatile byte[] reservedMemory;

    private final Thread.UncaughtExceptionHandler defaultUEH;

    public CrashLogs() {
        this.defaultUEH = Thread.getDefaultUncaughtExceptionHandler();
    }

    public static void updateOOMReserve() {
        if (reservedMemory == null) {
            reservedMemory = new byte[5 * 1024 * 1024];
        }
    }

    @Override
    public void uncaughtException(@NonNull Thread t, @NonNull Throwable e) {
        if (e instanceof OutOfMemoryError && reservedMemory != null) {
            reservedMemory = null;

            try {
                org.telegram.messenger.FileLog.e(e);
            } catch (Throwable ignored) {}
        }

        try {
            saveCrashLogs(e);
        } catch (Throwable ignored) {}

        try {
            com.th3nekit.finegram.plugins.FGSafeMode.onCrash();
        } catch (Throwable ignored) {}

        try {
            java.io.StringWriter trace = new java.io.StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            com.th3nekit.finegram.plugins.FGPluginsController.rememberCrashFromStack(trace.toString());
        } catch (Throwable ignored) {}

        if (defaultUEH != null) {
            defaultUEH.uncaughtException(t, e);
        } else {
            System.exit(10);
        }
    }

    private static File getLogFile() {
        return new File(ApplicationLoader.getFilesDirFixed(), "last_crash.log");
    }

    private static File getShareLogFile() {
        return new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), "Logcat-" + System.currentTimeMillis() + ".log");
    }

    private static void saveCrashLogs(Throwable throwable) throws IOException {
        File file = getLogFile();

        try (PrintWriter writer = new PrintWriter(new FileOutputStream(file, false))) {
            throwable.printStackTrace(writer);
            writer.println();
            writer.print(NavigationDiagnostics.snapshot());
        }
    }

    public static boolean isCrashed() {
        com.th3nekit.finegram.plugins.FGSafeMode.checkPreviousExit();
        return getLogFile().exists();
    }

    public static void saveExitInfo(String description, String trace) {
        final File file = getLogFile();
        if (file.exists()) {
            return;
        }
        try (PrintWriter writer = new PrintWriter(new FileOutputStream(file, false))) {
            writer.println(description);
            if (trace != null) {
                writer.println();
                writer.println(trace);
            }
        } catch (IOException e) {
            FinegramLogger.e(e);
        }
    }

    private static File shareLogs() throws IOException {
        File file = getShareLogFile();
        try (BufferedReader reader = new BufferedReader(new FileReader(getLogFile()));
             BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            writer.write("Plugins: " + com.th3nekit.finegram.plugins.FGPluginsController.enabledPluginsForReport());
            writer.newLine();
            writer.write("Safe mode at export: " + com.th3nekit.finegram.plugins.FGSafeMode.isActive());
            writer.newLine();
            writer.newLine();
            char[] buffer = new char[8192];
            int count;
            while ((count = reader.read(buffer)) != -1) writer.write(buffer, 0, count);
        }
        return file;
    }

    private static final int MAX_CRASH_CAPTION_LENGTH = 960;
    private static final int MAX_CRASH_SUMMARY_LENGTH = 180;
    private static final int MAX_PLUGINS_LENGTH = 120;

    private static String getPerformanceClassString() {
        return switch (SharedConfig.getDevicePerformanceClass()) {
            case SharedConfig.PERFORMANCE_CLASS_LOW -> LocaleController.getString(org.telegram.messenger.R.string.FG_Report_PerfLow);
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE -> LocaleController.getString(org.telegram.messenger.R.string.FG_Report_PerfAverage);
            case SharedConfig.PERFORMANCE_CLASS_HIGH -> LocaleController.getString(org.telegram.messenger.R.string.FG_Report_PerfHigh);
            default -> LocaleController.getString(org.telegram.messenger.R.string.FG_Report_PerfUnknown);
        };
    }

    private static String yesNo(boolean value) {
        return LocaleController.getString(value ? org.telegram.messenger.R.string.FG_Report_Yes : org.telegram.messenger.R.string.FG_Report_No);
    }

    private static String clampText(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, Math.max(0, maxLength - 1)) + "…";
    }

    private static String buildDeviceString() {
        String manufacturer = Build.MANUFACTURER != null ? FGResourcesHelper.INSTANCE.capitalize(Build.MANUFACTURER.trim()) : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        if (manufacturer.isEmpty()) {
            return model;
        }
        if (model.isEmpty()) {
            return manufacturer;
        }
        if (model.toLowerCase(Locale.US).startsWith(manufacturer.toLowerCase(Locale.US))) {
            return model;
        }
        return manufacturer + " " + model;
    }

    private static String readCrashSummary() {
        File file = getLogFile();
        if (!file.isFile() || !file.canRead()) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    return clampText(trimmed, MAX_CRASH_SUMMARY_LENGTH);
                }
            }
        } catch (IOException ignored) {
        }
        return "";
    }

    private static String buildPluginsLine() {
        String plugins = "";
        try {
            plugins = FGPluginsController.enabledPluginsForReport();
        } catch (Throwable ignored) {
        }
        boolean safeMode = false;
        try {
            safeMode = FGSafeMode.isActive();
        } catch (Throwable ignored) {
        }
        String trimmed = plugins != null ? plugins.trim() : "";
        boolean hasPlugins = !trimmed.isEmpty()
                && !"нет".equalsIgnoreCase(trimmed)
                && !"none".equalsIgnoreCase(trimmed);
        if (!hasPlugins && !safeMode) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (hasPlugins) {
            sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Plugins))
                    .append(": ").append(clampText(trimmed, MAX_PLUGINS_LENGTH));
            if (safeMode) {
                sb.append(" (").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_SafeMode)).append(")");
            }
        } else {
            sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Plugins))
                    .append(": ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_SafeMode));
        }
        return sb.toString();
    }

    private static String buildDetailsBlock() {
        StringBuilder sb = new StringBuilder();
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_App))
                .append(": ").append(FGResourcesHelper.getAppName()).append(" ")
                .append(FGResourcesHelper.getFinegramVersion())
                .append(" (").append(FGResourcesHelper.getAbiCode()).append(") • ")
                .append(FGResourcesHelper.getBuildType()).append(" (").append(FGResourcesHelper.getBuildDate()).append(")\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_TelegramBase))
                .append(": ").append(BuildVars.BUILD_VERSION_STRING)
                .append(" (").append(FGResourcesHelper.getSourceCodeVersion()).append(")\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Device))
                .append(": ").append(buildDeviceString()).append("\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_System))
                .append(": Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(") • ")
                .append(AndroidUtilities.displaySize.x).append("×").append(AndroidUtilities.displaySize.y)
                .append(" (").append(AndroidUtilities.densityDpi).append(" dpi)\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Performance))
                .append(": ").append(getPerformanceClassString())
                .append(" • ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_GooglePlay))
                .append(": ").append(yesNo(ApplicationLoader.hasPlayServices)).append("\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Camera))
                .append(": ").append(CameraPreferencesEntry.getCameraName())
                .append(" • ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_DualCamera))
                .append(": ").append(yesNo(FinegramCameraConfig.INSTANCE.getUseDualCamera())).append("\n");
        sb.append("• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Locale))
                .append(": ").append(LocaleController.getSystemLocaleStringIso639());
        String pluginsLine = buildPluginsLine();
        if (!pluginsLine.isEmpty()) {
            sb.append("\n").append(pluginsLine);
        }
        return sb.toString();
    }

    private static long crashTime() {
        final long modified = getLogFile().lastModified();
        return modified > 0 ? modified : System.currentTimeMillis();
    }

    private static String getCrashReportMessage() {
        StringBuilder sb = new StringBuilder();
        sb.append(LocaleController.getString(org.telegram.messenger.R.string.FG_CrashReport_Title));
        String summary = readCrashSummary();
        if (!summary.isEmpty()) {
            sb.append("\n\n").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Error))
                    .append(": ").append(summary);
        }
        sb.append("\n\n").append(buildDetailsBlock());
        sb.append("\n• ").append(LocaleController.getString(org.telegram.messenger.R.string.FG_Report_CrashTime))
                .append(": ").append(LocaleController.getInstance().getFormatterStats().format(crashTime()));

        String tail = "\n\n#crash";
        String nav = NavigationDiagnostics.latest();
        if (!nav.isEmpty()) {
            int allowed = MAX_CRASH_CAPTION_LENGTH - sb.length() - tail.length();
            if (allowed > 24) {
                sb.append(nav.length() <= allowed ? nav : clampText(nav, allowed));
            }
        }
        sb.append(tail);
        return sb.toString();
    }

    public static String getReportMessage() {
        return LocaleController.getString(org.telegram.messenger.R.string.FG_BugReport_Title) + "\n\n" +
                LocaleController.getString(org.telegram.messenger.R.string.FG_Report_Description) + "\n—\n\n" +
                buildDetailsBlock() +
                NavigationDiagnostics.latest();
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void deleteCrashLogs() {
        File file = getLogFile();
        if (file.exists()) {
            file.delete();
        }
    }

    public static void sendCrashLogs(Activity activity, CrashReportBottomSheet bottomSheet) {
        try {
            BaseFragment fragment = LaunchActivity.getLastFragment();
            if (fragment == null || fragment.getParentActivity() != activity) {
                return;
            }
            File logFile = CrashLogs.shareLogs();
            bottomSheet.dismiss();
            FGFileSender.pickChatAndSend(fragment, logFile, CrashLogs.getCrashReportMessage());
        } catch (IOException e) {
            FinegramLogger.e(e);
        }
    }

}
