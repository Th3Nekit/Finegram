/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.wrapped;

import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.text.NumberFormat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;

public final class FGWrappedStats {

    public static final int PERIOD_PREVIOUS_MONTH = 0;
    public static final int PERIOD_CURRENT_MONTH = 1;
    public static final int PERIOD_YEAR = 2;

    public static final class Person {
        public long dialogId;
        public TLObject peer;
        public int count;
    }

    public static final class Progress {
        public static final int STAGE_DIALOGS = 0;
        public static final int STAGE_MESSAGES = 1;
        public static final int STAGE_CALLS = 2;
        public static final int STAGE_ANALYZE = 3;
        public static final int STAGE_DONE = 4;

        public final float progress;
        public final int stage;
        public final int dialogsFound;
        public final int checkedChats;
        public final int totalChats;
        public final int messagesFound;
        public final int callsFound;
        public final int floodWaitSeconds;
        public final String currentChat;
        private String cachedTitle;
        private String cachedDetail;
        private String cachedSecondary;

        Progress(float progress, int stage, int dialogsFound, int checkedChats, int totalChats,
                 int messagesFound, int callsFound, int floodWaitSeconds, String currentChat) {
            this.progress = progress;
            this.stage = stage;
            this.dialogsFound = dialogsFound;
            this.checkedChats = checkedChats;
            this.totalChats = totalChats;
            this.messagesFound = messagesFound;
            this.callsFound = callsFound;
            this.floodWaitSeconds = floodWaitSeconds;
            this.currentChat = currentChat;
        }

        public String title() {
            if (cachedTitle != null) {
                return cachedTitle;
            }
            if (floodWaitSeconds > 0) {
                return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Flood);
            }
            switch (stage) {
                case STAGE_MESSAGES:
                    return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Messages);
                case STAGE_CALLS:
                    return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Calls);
                case STAGE_ANALYZE:
                    return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Analyze);
                case STAGE_DONE:
                    return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Done);
                default:
                    return cachedTitle = LocaleController.getString(R.string.FG_Wrapped_Stage_Dialogs);
            }
        }

        public String detail() {
            if (cachedDetail != null) {
                return cachedDetail;
            }
            String messagesText = NumberFormat.getIntegerInstance(LocaleController.getInstance().getCurrentLocale()).format(messagesFound);
            if (floodWaitSeconds > 0) {
                if (totalChats > 0 && stage == STAGE_MESSAGES) {
                    return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_Flood, floodWaitSeconds, checkedChats, totalChats);
                }
                return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_FloodSimple, floodWaitSeconds);
            }
            switch (stage) {
                case STAGE_MESSAGES:
                    return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_Messages, checkedChats, totalChats, messagesText);
                case STAGE_CALLS:
                    return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_Calls, callsFound, messagesText);
                case STAGE_ANALYZE:
                    return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_Analyze, messagesText);
                case STAGE_DONE:
                    return cachedDetail = LocaleController.getString(R.string.FG_Wrapped_Notif_ReadyText);
                default:
                    return cachedDetail = LocaleController.formatString(R.string.FG_Wrapped_Detail_Dialogs, dialogsFound);
            }
        }

        public String secondaryDetail() {
            if (cachedSecondary != null) {
                return cachedSecondary;
            }
            if (stage == STAGE_MESSAGES && floodWaitSeconds == 0 && currentChat != null && !currentChat.isEmpty()) {
                return cachedSecondary = LocaleController.formatString(R.string.FG_Wrapped_Detail_CurrentChat, currentChat);
            }
            return cachedSecondary = "";
        }
    }

    public interface Listener {
        void onProgress(Progress progress);

        void onDone(FGWrappedStats stats);

        default void onCancelled() {
        }
    }

    public final int account;
    private final long userId;
    private final TimeZone timeZone;
    public final int period;
    public final int start;
    public final int end;
    public final int month;
    public final int year;

    public int total;
    public int chats;
    public final ArrayList<Person> top = new ArrayList<>();
    public final int[] hours = new int[24];
    public int sampled;
    public long sampledChars;
    public int longest;
    public TLRPC.Document sticker;
    public MessageObject stickerParent;
    public int stickerCount;
    public int stickersSampled;
    public int voice;
    public int rounds;
    public int photos;
    public int calls;
    public int callSeconds;
    public TLObject callPeer;
    public int callPeerSeconds;
    public String word;
    public int wordCount;
    public int activeDays;
    public int checkedChats;
    public boolean partial;
    public boolean chatsLimited;
    public int mediaChats;
    private long collectedAt;
    private static long cacheMs(FGWrappedStats stats) {
        if (stats.partial) {
            return 10 * 60_000L;
        }
        return stats.period == PERIOD_PREVIOUS_MONTH ? 12 * 60 * 60_000L : 30 * 60_000L;
    }

    private static final HashMap<String, FGWrappedStats> cache = new HashMap<>();
    private static final HashMap<String, Collector> activeCollectors = new HashMap<>();

    private static final HashSet<String> STOP = new HashSet<>();

    static {
        Collections.addAll(STOP,
                "это", "этот", "эта", "эти", "этого", "этом", "этой", "этим", "этих", "что", "чтобы", "чего", "чем", "как",
                "так", "там", "тут", "тоже", "также", "когда", "если", "есть", "нету", "было", "были", "была", "будет",
                "будут", "буду", "будешь", "будем", "быть", "очень", "можно", "нельзя", "надо", "нужно", "нужен", "нужна",
                "сейчас", "потом", "только", "вообще", "короче", "ладно", "вроде", "типа", "почему", "зачем", "который",
                "которые", "которая", "которой", "которых", "просто", "меня", "тебя", "тебе", "себя", "себе", "него",
                "неё", "нее", "них", "нам", "вам", "нас", "вас", "ваш", "наш", "наша", "мой", "моя", "мои", "моё", "твой",
                "твоя", "твои", "свой", "своя", "свои", "того", "даже", "уже", "еще", "ещё", "ведь", "либо", "или", "где",
                "куда", "откуда", "сколько", "какой", "какая", "какие", "какое", "такой", "такая", "такие", "такое", "всех",
                "всё", "все", "весь", "всего", "всем", "тогда", "сегодня", "завтра", "вчера", "блин", "давай", "давайте",
                "хорошо", "окей", "спасибо", "привет", "пока", "может", "могу", "можешь", "могут", "мочь", "хочу",
                "хочешь", "хотел", "хотела", "думаю", "знаю", "знаешь", "понял", "поняла", "понятно", "кстати", "конечно",
                "наверное", "наверно", "реально", "щас", "типо", "вот", "через", "после", "перед", "между", "около",
                "пусть", "почти", "опять", "снова", "совсем", "больше", "меньше", "много", "мало", "лучше", "хуже",
                "потому", "поэтому", "чтоли", "чтото", "ничего", "никто", "нечего", "сразу", "всегда", "никогда", "иногда",
                "здесь", "оттуда", "отсюда", "такого", "этому", "которого", "сказал", "сказала", "говорю", "говорит",
                "делать", "сделать", "делаю", "сделал", "сделала", "смотри", "посмотри", "вижу", "видел", "пишу", "написал",
                "you", "the", "and", "that", "this", "with", "have", "just", "what", "your", "from", "they", "will",
                "there", "about", "would", "like", "yeah", "okay", "when", "then", "them", "were", "been", "here", "dont",
                "http", "https", "www", "com", "html", "null", "true", "false", "hash", "test", "user", "admin");
    }

    private FGWrappedStats(int account, int period, long now) {
        this.account = account;
        this.period = period;
        userId = UserConfig.getInstance(account).getClientUserId();
        timeZone = TimeZone.getDefault();
        Calendar calendar = Calendar.getInstance(timeZone);
        calendar.setTimeInMillis(now);
        int nowYear = calendar.get(Calendar.YEAR);
        int nowMonth = calendar.get(Calendar.MONTH);
        Calendar from = Calendar.getInstance(timeZone);
        from.clear();
        Calendar to = Calendar.getInstance(timeZone);
        to.clear();
        if (period == PERIOD_YEAR) {
            int wrapped = wrappedYear(calendar);
            from.set(wrapped, Calendar.JANUARY, 1, 0, 0, 0);
            to.set(wrapped + 1, Calendar.JANUARY, 1, 0, 0, 0);
            year = wrapped;
            month = -1;
        } else if (period == PERIOD_CURRENT_MONTH) {
            from.set(nowYear, nowMonth, 1, 0, 0, 0);
            to.set(nowYear, nowMonth, 1, 0, 0, 0);
            to.add(Calendar.MONTH, 1);
            year = nowYear;
            month = nowMonth;
        } else {
            from.set(nowYear, nowMonth, 1, 0, 0, 0);
            from.add(Calendar.MONTH, -1);
            to.set(nowYear, nowMonth, 1, 0, 0, 0);
            year = from.get(Calendar.YEAR);
            month = from.get(Calendar.MONTH);
        }
        start = (int) (from.getTimeInMillis() / 1000L);
        end = (int) (Math.min(to.getTimeInMillis(), now) / 1000L);
    }

    public static int wrappedYear(Calendar calendar) {
        int year = calendar.get(Calendar.YEAR);
        return calendar.get(Calendar.MONTH) == Calendar.JANUARY ? year - 1 : year;
    }

    public static int[] previousMonth() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.add(Calendar.MONTH, -1);
        return new int[]{calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH)};
    }

    public boolean isYear() {
        return period == PERIOD_YEAR;
    }

    private static String buildKey(FGWrappedStats stats) {
        return stats.account + "_" + stats.userId + "_" + stats.period + "_" + stats.start
                + "_" + stats.timeZone.getID();
    }

    private static Collector findActiveCollector(int account, int period) {
        FGWrappedStats probe = new FGWrappedStats(account, period, System.currentTimeMillis());
        Collector exact = activeCollectors.get(buildKey(probe));
        if (exact != null) {
            return exact;
        }
        for (Collector candidate : activeCollectors.values()) {
            if (candidate.s.account == account && candidate.s.period == period) {
                return candidate;
            }
        }
        return null;
    }

    public static boolean isCollecting(int account, int period) {
        return findActiveCollector(account, period) != null;
    }

    public static Progress getActiveProgress(int account, int period) {
        Collector collector = findActiveCollector(account, period);
        return collector != null ? collector.currentProgress() : null;
    }

    public static boolean hasUiListener(int account, int period) {
        Collector collector = findActiveCollector(account, period);
        return collector != null && collector.hasListeners();
    }

    public static void cancel(int account, int period) {
        Collector collector = findActiveCollector(account, period);
        if (collector != null) {
            collector.cancel();
        }
        FGWrappedService.onCancelled(account, period);
    }

    public static Runnable collect(int account, int period, Listener listener) {
        FGWrappedStats stats = new FGWrappedStats(account, period, System.currentTimeMillis());
        long now = SystemClock.elapsedRealtime();
        cache.entrySet().removeIf(entry -> now - entry.getValue().collectedAt >= cacheMs(entry.getValue()));
        String prefix = account + "_";
        String key = buildKey(stats);
        FGWrappedStats cached = cache.get(key);
        if (cached != null) {
            final boolean[] cancelled = new boolean[1];
            Runnable deliver = () -> {
                if (cancelled[0] || UserConfig.getInstance(account).getClientUserId() != cached.userId) {
                    return;
                }
                if (listener != null) {
                    listener.onProgress(new Progress(1f, Progress.STAGE_DONE, cached.chats, cached.checkedChats,
                            cached.chats, cached.total, cached.calls, 0, null));
                    if (!cancelled[0] && UserConfig.getInstance(account).getClientUserId() == cached.userId) {
                        listener.onDone(cached);
                    }
                }
            };
            AndroidUtilities.runOnUIThread(deliver);
            return () -> {
                cancelled[0] = true;
                AndroidUtilities.cancelRunOnUIThread(deliver);
            };
        }
        Collector existing = activeCollectors.get(key);
        if (existing != null) {
            existing.addListener(listener);
            Progress snapshot = existing.currentProgress();
            AndroidUtilities.runOnUIThread(() -> {
                if (listener != null && existing.hasListener(listener)) {
                    listener.onProgress(snapshot);
                }
            });
            return () -> existing.removeListener(listener);
        }
        cache.entrySet().removeIf(entry -> entry.getKey().startsWith(prefix) && !entry.getKey().equals(key)
                && (entry.getValue().period == period || entry.getValue().userId != stats.userId));
        Collector collector = new Collector(stats, key);
        collector.addListener(listener);
        activeCollectors.put(key, collector);
        FGWrappedService.start(account, period, collector.currentProgress());
        collector.start();
        return () -> collector.removeListener(listener);
    }

    private static final class Collector {
        private static final int CONCURRENCY = 3;
        private static final long REQUEST_TIMEOUT_MS = 20_000;
        private static final long STALL_MS = 60_000;
        private static final int MAX_RETRIES = 3;
        private static final int MAX_FLOOD_SECONDS = 240;
        private static final int DIALOG_PAGE = 100;
        private static final int DIALOG_PAGES = 60;
        private static final int MESSAGE_PAGE = 100;
        private static final int CHAT_PAGES = 400;

        private static final class Request {
            final org.telegram.tgnet.TLMethod<?> req;
            final Utilities.Callback<TLObject> callback;
            final String chatTitle;
            int retries;

            Request(org.telegram.tgnet.TLMethod<?> req, Utilities.Callback<TLObject> callback, String chatTitle) {
                this.req = req;
                this.callback = callback;
                this.chatTitle = chatTitle;
            }
        }

        private static final class WordStat {
            int count;
            final long[] days = new long[6];
            long chat;
            boolean manyChats;
            int spread;
        }

        private final FGWrappedStats s;
        private final String key;
        private final ArrayList<Listener> listeners = new ArrayList<>();
        private final ArrayDeque<Request> pending = new ArrayDeque<>();
        private final ArrayList<Person> candidates = new ArrayList<>();
        private final ArrayList<Person> active = new ArrayList<>();
        private final HashMap<Long, Integer> dialogDates = new HashMap<>();
        private final HashMap<Long, HashSet<Integer>> callIds = new HashMap<>();
        private final HashMap<Long, Integer> callTotals = new HashMap<>();
        private final ArrayList<Integer> requestIds = new ArrayList<>();
        private final HashMap<Long, Integer> stickerCounts = new HashMap<>();
        private final HashMap<Long, TLRPC.Message> stickerMessages = new HashMap<>();
        private final HashMap<String, WordStat> words = new HashMap<>();
        private final long[] activeDayBits = new long[6];
        private int inFlight;
        private int concurrency = CONCURRENCY;
        private long pausedUntil;
        private int stageLeft;
        private Runnable stageDone;
        private int stageCompleted;
        private int stage;
        private int messagesFound;
        private String currentChat;
        private float reportedProgress;
        private Progress lastSnapshot;
        private long lastNotifyAt;
        private int lastNotifyStage = -1;
        private int lastNotifyFlood = -1;
        private long startedAt;
        private final ArrayList<Runnable> scheduled = new ArrayList<>();
        private volatile boolean cancelled;
        private boolean finished;
        private long lastProgress;

        private final Runnable resume = new Runnable() {
            @Override
            public void run() {
                scheduled.remove(this);
                pump();
            }
        };

        private final Runnable watchdog = new Runnable() {
            @Override
            public void run() {
                if (isCancelled() || finished) {
                    return;
                }
                long now = SystemClock.elapsedRealtime();
                long budget = s.isYear() ? 15 * 60_000L : 8 * 60_000L;
                if (now < pausedUntil) {
                    lastProgress = now;
                }
                if (now - lastProgress >= STALL_MS || now - startedAt >= budget) {
                    s.partial = true;
                    finish();
                    return;
                }
                if (now < pausedUntil) {
                    notifyProgress(true);
                    AndroidUtilities.runOnUIThread(this, 1000);
                } else {
                    AndroidUtilities.runOnUIThread(this, 2000);
                }
            }
        };

        Collector(FGWrappedStats stats, String key) {
            this.s = stats;
            this.key = key;
        }

        void addListener(Listener listener) {
            if (listener != null && !listeners.contains(listener)) {
                listeners.add(listener);
            }
        }

        void removeListener(Listener listener) {
            listeners.remove(listener);
        }

        boolean hasListener(Listener listener) {
            return listeners.contains(listener);
        }

        boolean hasListeners() {
            return !listeners.isEmpty();
        }

        Progress currentProgress() {
            if (lastSnapshot != null) {
                return lastSnapshot;
            }
            long now = SystemClock.elapsedRealtime();
            int floodWait = pausedUntil > now ? Math.max(1, (int) ((pausedUntil - now + 999L) / 1000L)) : 0;
            return buildProgress(now, floodWait);
        }

        private Progress buildProgress(long now, int floodWait) {
            return new Progress(reportedProgress, stage, dialogDates.size(), s.checkedChats,
                    candidates.size(), messagesFound, s.calls, floodWait, currentChat);
        }

        private void notifyProgress() {
            notifyProgress(false);
        }

        private void notifyProgress(boolean force) {
            if (isCancelled()) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            int floodWait = pausedUntil > now ? Math.max(1, (int) ((pausedUntil - now + 999L) / 1000L)) : 0;
            if (!force && stage == lastNotifyStage && floodWait == lastNotifyFlood && now - lastNotifyAt < 200) {
                return;
            }
            lastNotifyAt = now;
            lastNotifyStage = stage;
            lastNotifyFlood = floodWait;
            Progress snapshot = buildProgress(now, floodWait);
            lastSnapshot = snapshot;
            FGWrappedService.onProgress(s.account, s.period, snapshot);
            if (!listeners.isEmpty()) {
                ArrayList<Listener> copy = new ArrayList<>(listeners);
                for (Listener item : copy) {
                    if (item != null && listeners.contains(item)) {
                        item.onProgress(snapshot);
                    }
                }
            }
        }

        private static String chatTitle(TLObject peer) {
            String raw = null;
            if (peer instanceof TLGen_User) {
                raw = UserObject.getUserName((TLGen_User) peer);
            } else if (peer instanceof TLGen_Chat) {
                raw = ((TLGen_Chat) peer).title;
            }
            if (raw == null) {
                return "";
            }
            String trimmed = raw.trim();
            return trimmed.length() > 28 ? trimmed.substring(0, 27) + "…" : trimmed;
        }

        void cancel() {
            if (cancelled) {
                return;
            }
            cancelled = true;
            if (activeCollectors.get(key) == this) {
                activeCollectors.remove(key);
            }
            cleanup();
            ArrayList<Listener> copy = new ArrayList<>(listeners);
            listeners.clear();
            for (Listener item : copy) {
                if (item != null) {
                    item.onCancelled();
                }
            }
        }

        private boolean isCancelled() {
            if (!cancelled && UserConfig.getInstance(s.account).getClientUserId() != s.userId) {
                cancel();
            }
            return cancelled;
        }

        private void cleanup() {
            pending.clear();
            stageDone = null;
            for (Runnable runnable : scheduled) {
                AndroidUtilities.cancelRunOnUIThread(runnable);
            }
            scheduled.clear();
            AndroidUtilities.cancelRunOnUIThread(watchdog);
            ConnectionsManager connections = ConnectionsManager.getInstance(s.account);
            for (int id : requestIds) {
                connections.cancelRequest(id, true);
            }
            requestIds.clear();
        }

        void start() {
            if (isCancelled()) {
                return;
            }
            lastProgress = SystemClock.elapsedRealtime();
            startedAt = lastProgress;
            AndroidUtilities.runOnUIThread(watchdog, 2000);
            MessagesController controller = MessagesController.getInstance(s.account);
            for (TLGen_Dialog dialog : controller.getAllDialogs()) {
                if (dialog.last_message_date >= s.start) {
                    noteDialog(dialog.id, dialog.last_message_date);
                }
            }
            stage = Progress.STAGE_DIALOGS;
            notifyProgress(true);
            beginStage(this::afterDialogs);
            loadDialogs(0, 0, 0, new TLGen_InputPeer_inputPeerEmpty(), 0);
            loadDialogs(1, 0, 0, new TLGen_InputPeer_inputPeerEmpty(), 0);
            endStageSetup();
        }

        private void noteDialog(long dialogId, int date) {
            Integer prev = dialogDates.get(dialogId);
            if (prev == null || prev < date) {
                dialogDates.put(dialogId, date);
            }
        }

        private void loadDialogs(int folder, int offsetDate, int offsetId, TLGen_InputPeer offsetPeer, int page) {
            TLMethod_messages_getDialogs req = new TLMethod_messages_getDialogs();
            req.flags |= 2;
            req.folder_id = folder;
            req.exclude_pinned = false;
            req.offset_date = offsetDate;
            req.offset_id = offsetId;
            req.offset_peer = offsetPeer;
            req.limit = DIALOG_PAGE;
            req.hash = 0;
            enqueue(req, response -> {
                if (!(response instanceof TLGen_messages_Dialogs) || response instanceof TLGen_messages_Dialogs_dialogsNotModified) {
                    s.chatsLimited = true;
                    return;
                }
                TLGen_messages_Dialogs res = (TLGen_messages_Dialogs) response;
                MessagesController controller = MessagesController.getInstance(s.account);
                controller.putUsers(res.users, false);
                controller.putChats(res.chats, false);
                HashMap<Long, TLRPC.Message> tops = new HashMap<>();
                for (TLRPC.Message message : res.messages) {
                    if (message != null) {
                        long dialogId = MessageObject.getDialogId(message);
                        TLRPC.Message prev = tops.get(dialogId);
                        if (prev == null || message.id > prev.id) {
                            tops.put(dialogId, message);
                        }
                    }
                }
                TLRPC.Message last = null;
                long lastDialog = 0;
                boolean older = false;
                for (TLGen_Dialog dialog : res.dialogs) {
                    if (dialog == null || dialog instanceof TLGen_Dialog_dialogFolder || dialog.peer == null) {
                        continue;
                    }
                    long dialogId = DialogObject.getPeerDialogId(dialog.peer);
                    TLRPC.Message top = tops.get(dialogId);
                    if (top == null || top.id != dialog.top_message) {
                        continue;
                    }
                    if (top.date >= s.start) {
                        noteDialog(dialogId, top.date);
                    }
                    if (!dialog.pinned) {
                        last = top;
                        lastDialog = dialogId;
                        if (top.date < s.start) {
                            older = true;
                        }
                    }
                }
                boolean more = res instanceof TLGen_messages_Dialogs_dialogsSlice && !res.dialogs.isEmpty();
                if (!more || older || last == null) {
                    return;
                }
                if (page + 1 >= DIALOG_PAGES || last.date == offsetDate && last.id == offsetId) {
                    s.chatsLimited = true;
                    return;
                }
                TLGen_InputPeer peer = controller.getInputPeer(lastDialog);
                if (peer == null) {
                    peer = new TLGen_InputPeer_inputPeerEmpty();
                }
                loadDialogs(folder, last.date, last.id, peer, page + 1);
            });
        }

        private void afterDialogs() {
            MessagesController controller = MessagesController.getInstance(s.account);
            long self = UserConfig.getInstance(s.account).getClientUserId();
            int limit = s.isYear() ? 1500 : 600;
            ArrayList<Map.Entry<Long, Integer>> dialogs = new ArrayList<>(dialogDates.entrySet());
            Collections.sort(dialogs, (a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (Map.Entry<Long, Integer> entry : dialogs) {
                long id = entry.getKey();
                if (id == self || DialogObject.isEncryptedDialog(id)) {
                    continue;
                }
                Person person = new Person();
                if (DialogObject.isUserDialog(id)) {
                    TLGen_User user = controller.getUser(id);
                    if (user == null || user.bot || user.deleted || user.self || UserObject.isService(user.id)) {
                        continue;
                    }
                    person.peer = user;
                } else {
                    TLGen_Chat chat = controller.getChat(-id);
                    if (chat == null || ChatObject.isChannelAndNotMegaGroup(chat)) {
                        continue;
                    }
                    person.peer = chat;
                }
                person.dialogId = id;
                if (candidates.size() >= limit) {
                    s.chatsLimited = true;
                    continue;
                }
                candidates.add(person);
            }
            stage = Progress.STAGE_MESSAGES;
            reportedProgress = Math.max(reportedProgress, 0.1f);
            beginStage(this::afterMessages);
            for (Person person : candidates) {
                TLGen_InputPeer peer = controller.getInputPeer(person.dialogId);
                if (peer == null) {
                    s.partial = true;
                    continue;
                }
                loadMessages(person, peer, 0, 0, chatTitle(person.peer));
            }
            notifyProgress(true);
            endStageSetup();
        }

        private void loadMessages(Person person, TLGen_InputPeer peer, int offsetId, int page, String title) {
            TLMethod_messages_search req = new TLMethod_messages_search();
            req.peer = peer;
            req.q = "";
            req.from_id = new TLGen_InputPeer_inputPeerSelf();
            req.filter = new TLGen_MessagesFilter_inputMessagesFilterEmpty();
            req.min_date = s.start - 1;
            req.max_date = s.end;
            req.offset_id = offsetId;
            req.limit = MESSAGE_PAGE;
            enqueue(req, response -> {
                if (!(response instanceof TLGen_messages_Messages)) {
                    if (page == 0) {
                        s.checkedChats++;
                    }
                    return;
                }
                if (page == 0) {
                    s.checkedChats++;
                }
                ArrayList<TLRPC.Message> messages = ((TLGen_messages_Messages) response).messages;
                if (messages.isEmpty()) {
                    return;
                }
                ArrayList<TLRPC.Message> mine = new ArrayList<>();
                boolean older = false;
                for (TLRPC.Message message : messages) {
                    if (message == null) {
                        continue;
                    }
                    if (message.date < s.start) {
                        older = true;
                        continue;
                    }
                    if (message.date >= s.end || !message.out) {
                        continue;
                    }
                    mine.add(message);
                }
                person.count += mine.size();
                messagesFound += mine.size();
                if (!mine.isEmpty()) {
                    final long dialogId = person.dialogId;
                    Utilities.searchQueue.postRunnable(() -> {
                        if (!cancelled) {
                            try {
                                analyze(dialogId, mine);
                            } catch (Throwable error) {
                                FileLog.e(error);
                            }
                        }
                    });
                }
                int last = messages.get(messages.size() - 1).id;
                if (older || last == offsetId) {
                    return;
                }
                if (page + 1 >= CHAT_PAGES) {
                    s.partial = true;
                    return;
                }
                loadMessages(person, peer, last, page + 1, title);
            }, title);
        }

        private void afterMessages() {
            active.clear();
            for (Person person : candidates) {
                if (person.count > 0) {
                    s.total += person.count;
                    active.add(person);
                }
            }
            s.chats = active.size();
            s.mediaChats = active.size();
            Collections.sort(active, (a, b) -> Integer.compare(b.count, a.count));
            for (int i = 0; i < Math.min(5, active.size()); i++) {
                s.top.add(active.get(i));
            }
            stage = Progress.STAGE_CALLS;
            currentChat = null;
            reportedProgress = Math.max(reportedProgress, 0.92f);
            beginStage(this::finish);
            loadCalls(0, 0);
            notifyProgress(true);
            endStageSetup();
        }

        private boolean firstMessage(HashMap<Long, HashSet<Integer>> ids, TLRPC.Message message) {
            long dialog = MessageObject.getDialogId(message);
            HashSet<Integer> messages = ids.get(dialog);
            if (messages == null) {
                ids.put(dialog, messages = new HashSet<>());
            }
            return messages.add(message.id);
        }

        private void loadCalls(int offsetId, int page) {
            TLMethod_messages_search req = new TLMethod_messages_search();
            req.peer = new TLGen_InputPeer_inputPeerEmpty();
            req.q = "";
            req.filter = new TLGen_MessagesFilter_inputMessagesFilterPhoneCalls();
            req.min_date = s.start - 1;
            req.max_date = s.end;
            req.offset_id = offsetId;
            req.limit = 100;
            enqueue(req, response -> {
                if (!(response instanceof TLGen_messages_Messages)) {
                    return;
                }
                TLGen_messages_Messages res = (TLGen_messages_Messages) response;
                int last = 0;
                boolean older = false;
                for (TLRPC.Message message : res.messages) {
                    last = message.id;
                    if (message.date < s.start) {
                        older = true;
                        continue;
                    }
                    if (message.date >= s.end || !firstMessage(callIds, message) || !(message.action instanceof TLGen_MessageAction_messageActionPhoneCall)) {
                        continue;
                    }
                    int duration = message.action.duration;
                    if (duration <= 0) {
                        continue;
                    }
                    s.calls++;
                    s.callSeconds += duration;
                    long dialogId = MessageObject.getDialogId(message);
                    Integer prev = callTotals.get(dialogId);
                    callTotals.put(dialogId, (prev == null ? 0 : prev) + duration);
                }
                if (!older && !res.messages.isEmpty() && last != 0 && last != offsetId) {
                    if (page < 40) {
                        loadCalls(last, page + 1);
                    } else {
                        s.partial = true;
                    }
                }
            });
        }

        private void finish() {
            if (isCancelled() || finished) {
                return;
            }
            finished = true;
            cleanup();
            if (s.top.isEmpty() && s.total == 0) {
                active.clear();
                for (Person person : candidates) {
                    if (person.count > 0) {
                        s.total += person.count;
                        active.add(person);
                    }
                }
                s.chats = active.size();
                s.mediaChats = active.size();
                Collections.sort(active, (a, b) -> Integer.compare(b.count, a.count));
                for (int i = 0; i < Math.min(5, active.size()); i++) {
                    s.top.add(active.get(i));
                }
            }
            MessagesController controller = MessagesController.getInstance(s.account);
            long best = 0;
            int bestSeconds = 0;
            for (Map.Entry<Long, Integer> entry : callTotals.entrySet()) {
                if (entry.getValue() > bestSeconds) {
                    bestSeconds = entry.getValue();
                    best = entry.getKey();
                }
            }
            if (best != 0) {
                s.callPeer = DialogObject.isUserDialog(best) ? controller.getUser(best) : controller.getChat(-best);
                s.callPeerSeconds = bestSeconds;
            }
            stage = Progress.STAGE_ANALYZE;
            currentChat = null;
            reportedProgress = Math.max(reportedProgress, 0.98f);
            notifyProgress(true);
            Utilities.searchQueue.postRunnable(() -> {
                if (cancelled) {
                    return;
                }
                try {
                    summarize();
                } catch (Throwable error) {
                    s.partial = true;
                    FileLog.e(error);
                }
                AndroidUtilities.runOnUIThread(this::deliver);
            });
        }

        private void deliver() {
            if (isCancelled()) {
                return;
            }
            if (activeCollectors.get(key) == this) {
                activeCollectors.remove(key);
            }
            if (s.sticker != null && s.stickerParent == null) {
                TLRPC.Message message = stickerMessages.get(s.sticker.id);
                if (message != null) {
                    try {
                        s.stickerParent = new MessageObject(s.account, message, false, false);
                    } catch (Throwable error) {
                        FileLog.e(error);
                    }
                }
            }
            s.collectedAt = SystemClock.elapsedRealtime();
            cache.put(key, s);
            stage = Progress.STAGE_DONE;
            reportedProgress = 1f;
            boolean hadUi = !listeners.isEmpty();
            notifyProgress(true);
            ArrayList<Listener> copy = new ArrayList<>(listeners);
            listeners.clear();
            for (Listener item : copy) {
                if (item != null) {
                    item.onDone(s);
                }
            }
            FGWrappedService.onFinished(s.account, s.period, hadUi);
        }

        private static boolean looksLikeCode(String text) {
            if (text.length() > 700) {
                return true;
            }
            int letters = 0;
            int symbols = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isLetter(c) || Character.isWhitespace(c)) {
                    letters++;
                } else if ("{}[]<>=_/\\|;:#$%^&*`~".indexOf(c) >= 0 || Character.isDigit(c)) {
                    symbols++;
                }
            }
            return symbols > 6 && symbols * 4 > letters;
        }

        private static final Pattern LAUGH_1 = Pattern.compile("(а?х+а+)+х*");
        private static final Pattern LAUGH_2 = Pattern.compile("(хе)+");
        private static final Pattern LAUGH_3 = Pattern.compile("(хи)+");
        private static final Pattern LAUGH_4 = Pattern.compile("(ah|ha)+h*");
        private static final Pattern LAUGH_5 = Pattern.compile("(lol)+");
        private static final Pattern LAUGH_6 = Pattern.compile(".*(.)\\1{2,}.*");

        private static boolean isLaugh(String word) {
            return LAUGH_1.matcher(word).matches() || LAUGH_2.matcher(word).matches()
                    || LAUGH_3.matcher(word).matches() || LAUGH_4.matcher(word).matches()
                    || LAUGH_5.matcher(word).matches() || LAUGH_6.matcher(word).matches();
        }

        private static boolean mark(long[] bits, int index) {
            if (index < 0 || index >= bits.length * 64) {
                return false;
            }
            long bit = 1L << (index & 63);
            boolean fresh = (bits[index >> 6] & bit) == 0;
            bits[index >> 6] |= bit;
            return fresh;
        }

        private void analyze(long chat, ArrayList<TLRPC.Message> messages) {
            Calendar calendar = Calendar.getInstance(s.timeZone);
            for (TLRPC.Message message : messages) {
                calendar.setTimeInMillis(message.date * 1000L);
                s.hours[calendar.get(Calendar.HOUR_OF_DAY)]++;
                int day = Math.max(0, (message.date - s.start) / 86400);
                if (mark(activeDayBits, day)) {
                    s.activeDays++;
                }
                s.sampled++;
                if (message.media instanceof TLRPC.TL_messageMediaPhoto) {
                    s.photos++;
                } else if (MessageObject.isRoundVideoMessage(message)) {
                    s.rounds++;
                } else if (MessageObject.isVoiceMessage(message)) {
                    s.voice++;
                } else if (message.media instanceof TLRPC.TL_messageMediaDocument && message.media.document != null) {
                    TLRPC.Document document = message.media.document;
                    if (MessageObject.isStickerDocument(document) || MessageObject.isAnimatedStickerDocument(document, true) || MessageObject.isVideoStickerDocument(document)) {
                        s.stickersSampled++;
                        Integer prev = stickerCounts.get(document.id);
                        stickerCounts.put(document.id, (prev == null ? 0 : prev) + 1);
                        if (!stickerMessages.containsKey(document.id)) {
                            stickerMessages.put(document.id, message);
                        }
                    }
                }
                String text = message.message;
                if (text == null || text.isEmpty() || message.fwd_from != null) {
                    continue;
                }
                int characters = text.codePointCount(0, text.length());
                s.sampledChars += characters;
                s.longest = Math.max(s.longest, characters);
                if (looksLikeCode(text)) {
                    continue;
                }
                boolean[] covered = new boolean[text.length()];
                if (message.entities != null) {
                    for (TLRPC.MessageEntity entity : message.entities) {
                        if (entity instanceof TLRPC.TL_messageEntityCustomEmoji || entity instanceof TLRPC.TL_messageEntityCode || entity instanceof TLRPC.TL_messageEntityPre
                                || entity instanceof TLRPC.TL_messageEntityUrl || entity instanceof TLRPC.TL_messageEntityTextUrl
                                || entity instanceof TLRPC.TL_messageEntityMention || entity instanceof TLRPC.TL_messageEntityHashtag
                                || entity instanceof TLRPC.TL_messageEntityBotCommand || entity instanceof TLRPC.TL_messageEntityEmail) {
                            for (int i = Math.max(0, entity.offset); i < Math.min(text.length(), (long) entity.offset + entity.length); i++) {
                                covered[i] = true;
                            }
                        }
                    }
                }
                StringBuilder current = new StringBuilder();
                for (int i = 0; i <= text.length(); i++) {
                    char c = i < text.length() ? text.charAt(i) : ' ';
                    boolean inside = i < text.length() && covered[i];
                    if (!inside && Character.isLetter(c)) {
                        current.append(c);
                        continue;
                    }
                    if (current.length() >= 4 && current.length() <= 18) {
                        String word = current.toString().toLowerCase(Locale.ROOT).replace('ё', 'е');
                        if (!STOP.contains(word) && !isLaugh(word)) {
                            WordStat stat = words.get(word);
                            if (stat == null) {
                                words.put(word, stat = new WordStat());
                                stat.chat = chat;
                            }
                            stat.count++;
                            if (mark(stat.days, day)) {
                                stat.spread++;
                            }
                            if (stat.chat != chat) {
                                stat.manyChats = true;
                            }
                        }
                    }
                    current.setLength(0);
                }
            }
        }

        private void summarize() {
            long bestSticker = 0;
            int bestStickerCount = 0;
            for (Map.Entry<Long, Integer> entry : stickerCounts.entrySet()) {
                if (entry.getValue() > bestStickerCount) {
                    bestStickerCount = entry.getValue();
                    bestSticker = entry.getKey();
                }
            }
            if (bestSticker != 0 && bestStickerCount >= 2) {
                TLRPC.Message message = stickerMessages.get(bestSticker);
                if (message != null && message.media != null) {
                    s.sticker = message.media.document;
                    s.stickerCount = bestStickerCount;
                }
            }
            int minDays = s.isYear() ? 6 : Math.max(3, Math.min(5, s.activeDays / 6));
            String bestWord = null;
            double bestScore = 0;
            for (Map.Entry<String, WordStat> entry : words.entrySet()) {
                WordStat stat = entry.getValue();
                if (stat.count < 5 || stat.spread < minDays) {
                    continue;
                }
                double score = stat.count * Math.sqrt(stat.spread) * (stat.manyChats ? 1.25 : 1.0);
                if (score > bestScore || score == bestScore && bestWord != null && entry.getKey().compareTo(bestWord) < 0) {
                    bestScore = score;
                    bestWord = entry.getKey();
                }
            }
            if (bestWord != null) {
                s.word = bestWord;
                s.wordCount = words.get(bestWord).count;
            }
        }

        private void beginStage(Runnable done) {
            stageDone = done;
            stageCompleted = 0;
            stageLeft = 1;
        }

        private void endStageSetup() {
            stageLeft--;
            pump();
        }

        private void enqueue(org.telegram.tgnet.TLMethod<?> req, Utilities.Callback<TLObject> callback) {
            enqueue(req, callback, null);
        }

        private void enqueue(org.telegram.tgnet.TLMethod<?> req, Utilities.Callback<TLObject> callback, String chatTitle) {
            stageLeft++;
            pending.add(new Request(req, callback, chatTitle));
        }

        private static boolean isRetryable(TLRPC.TL_error error) {
            if (error == null) {
                return true;
            }
            if (error.code == 400 || error.code == 403 || error.code == 406) {
                return false;
            }
            return error.code < 0 || error.code >= 500 || error.code == 420;
        }

        private void complete(Request request, TLObject response, boolean failed) {
            inFlight--;
            if (failed) {
                s.partial = true;
            }
            try {
                request.callback.run(response);
            } catch (Throwable error) {
                s.partial = true;
                FileLog.e(error);
            }
            stageCompleted++;
            stageLeft--;
            lastProgress = SystemClock.elapsedRealtime();
            float stageProgress = stageCompleted / (float) Math.max(1, stageCompleted + stageLeft);
            float from = stage == 0 ? 0f : stage == 1 ? 0.1f : 0.92f;
            float to = stage == 0 ? 0.1f : stage == 1 ? 0.92f : 0.98f;
            reportedProgress = Math.max(reportedProgress, from + (to - from) * stageProgress);
            notifyProgress();
            pump();
        }

        private void requeue(Request request, long delayMs) {
            inFlight--;
            pending.addFirst(request);
            long until = SystemClock.elapsedRealtime() + delayMs;
            if (until > pausedUntil) {
                pausedUntil = until;
            }
            lastProgress = SystemClock.elapsedRealtime();
            notifyProgress(true);
            pump();
        }

        private void send(Request request) {
            if (isCancelled() || finished) {
                return;
            }
            if (request.chatTitle != null && !request.chatTitle.isEmpty()) {
                currentChat = request.chatTitle;
            }
            final boolean[] answered = new boolean[1];
            final int[] id = new int[1];
            final Runnable[] timeout = new Runnable[1];
            id[0] = ConnectionsManager.getInstance(s.account).sendRequest(request.req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (answered[0] || isCancelled() || finished) {
                    return;
                }
                answered[0] = true;
                AndroidUtilities.cancelRunOnUIThread(timeout[0]);
                scheduled.remove(timeout[0]);
                requestIds.remove((Integer) id[0]);
                if (error == null) {
                    if (stage != Progress.STAGE_MESSAGES && response instanceof TLGen_messages_Messages) {
                        MessagesController controller = MessagesController.getInstance(s.account);
                        controller.putUsers(((TLGen_messages_Messages) response).users, false);
                        controller.putChats(((TLGen_messages_Messages) response).chats, false);
                    }
                    complete(request, response, false);
                    return;
                }
                if (error.text != null && error.text.startsWith("FLOOD_WAIT_")) {
                    int seconds = Math.max(1, Utilities.parseInt(error.text));
                    if (seconds <= MAX_FLOOD_SECONDS) {
                        concurrency = 1;
                        requeue(request, seconds * 1000L + 500);
                        return;
                    }
                    complete(request, null, true);
                    return;
                }
                if (isRetryable(error) && request.retries < MAX_RETRIES) {
                    request.retries++;
                    requeue(request, 1500L * request.retries);
                    return;
                }
                complete(request, null, isRetryable(error));
            }));
            requestIds.add(id[0]);
            timeout[0] = () -> {
                scheduled.remove(timeout[0]);
                if (answered[0] || isCancelled() || finished) {
                    return;
                }
                answered[0] = true;
                requestIds.remove((Integer) id[0]);
                ConnectionsManager.getInstance(s.account).cancelRequest(id[0], true);
                if (request.retries < MAX_RETRIES) {
                    request.retries++;
                    requeue(request, 1000L);
                } else {
                    complete(request, null, true);
                }
            };
            scheduled.add(timeout[0]);
            AndroidUtilities.runOnUIThread(timeout[0], REQUEST_TIMEOUT_MS);
        }

        private void pump() {
            if (isCancelled() || finished) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now < pausedUntil) {
                AndroidUtilities.cancelRunOnUIThread(resume);
                scheduled.remove(resume);
                scheduled.add(resume);
                AndroidUtilities.runOnUIThread(resume, pausedUntil - now);
                return;
            }
            while (inFlight < concurrency && !pending.isEmpty()) {
                inFlight++;
                send(pending.poll());
            }
            if (stageLeft <= 0 && inFlight == 0 && pending.isEmpty() && stageDone != null) {
                Runnable done = stageDone;
                stageDone = null;
                done.run();
            }
        }
    }
}
