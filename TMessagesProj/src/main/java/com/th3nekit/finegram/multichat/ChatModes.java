/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import org.telegram.tgnet.TLRPC;
import org.telegram.messenger.AndroidUtilities;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import androidx.core.app.ActivityCompat;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;

public final class ChatModes {
    private static final ChatModesState state = new ChatModesState();
    private static final WeakHashMap<BaseFragment, Binding> bindings = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Map<Integer, WeakReference<BaseFragment>>> results = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Map<Integer, WeakReference<BaseFragment>>> permissions = new WeakHashMap<>();

    private ChatModes() {}

    static void bind(BaseFragment fragment, SplitChatFragment host, int pane) {
        bindings.put(fragment, new Binding(host, pane));
        refresh(fragment);
    }

    static void unbind(BaseFragment fragment) {
        bindings.remove(fragment);
        state.remove(fragment.getClassGuid());
    }

    static void refresh(BaseFragment fragment) {
        Binding binding = bindings.get(fragment);
        if (binding == null) return;
        SplitChatFragment host = binding.host.get();
        if (host == null) {
            unbind(fragment);
            return;
        }
        ChatActivity chat = fragment instanceof ChatActivity ? (ChatActivity) fragment : null;
        state.update(fragment.getClassGuid(), fragment.getCurrentAccount(), host.owner(binding.pane),
                chat == null ? 0 : chat.getDialogId(), chat == null ? 0 : chat.getTopicId(),
                host.isPaneResumed(binding.pane, fragment), chat != null && host.isContentVisible(binding.pane),
                host.isInputOwner(binding.pane));
    }

    public static boolean isEmbedded(ChatActivity fragment) {
        return bindings.containsKey(fragment);
    }

    public static boolean ownsInput(BaseFragment fragment) {
        if (FloatingChatService.ownsInput()) return false;
        if (fragment == null || !bindings.containsKey(fragment)) return true;
        refresh(fragment);
        return unlocked() && state.ownsInput(fragment.getClassGuid());
    }

    public static boolean isInputPane(BaseFragment fragment) {
        if (FloatingChatService.ownsInput()) return false;
        Binding binding = bindings.get(fragment);
        SplitChatFragment host = binding == null ? null : binding.host.get();
        return binding == null || host != null && host.isSelectedInput(binding.pane, fragment);
    }

    public static boolean isHeaderOnly(ChatActivity fragment) {
        Binding binding = bindings.get(fragment);
        SplitChatFragment host = binding == null ? null : binding.host.get();
        return host != null && !host.isContentVisible(binding.pane) && !host.isInputOwner(binding.pane);
    }

    public static long inputGeneration(BaseFragment fragment) {
        Binding binding = bindings.get(fragment);
        SplitChatFragment host = binding == null ? null : binding.host.get();
        return host == null ? 0 : host.inputGeneration();
    }

    public static boolean canRead(ChatActivity fragment) {
        if (!bindings.containsKey(fragment)) return true;
        refresh(fragment);
        return unlocked() && state.canRead(fragment.getClassGuid());
    }

    public static boolean isVisible(int account, long dialogId, long topicId) {
        if (!unlocked() || !UserConfig.isValidAccount(account)) return false;
        long owner = UserConfig.getInstance(account).getClientUserId();
        return state.isVisible(account, owner, dialogId, topicId) || FloatingChatService.isVisible(account, dialogId, topicId);
    }

    static boolean unlocked() {
        return ApplicationLoader.isScreenOn && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    public static BaseFragment resolve(BaseFragment fragment) {
        return fragment instanceof SplitChatFragment ? ((SplitChatFragment) fragment).activeFragment() : fragment;
    }

    public static void openSplit(ChatActivity source) { begin(source, false); }
    public static void openSplit(BaseFragment host) { begin(host, false); }
    public static void openFloating(ChatActivity source) { begin(source, true); }
    public static void openFloating(BaseFragment host) { begin(host, true); }

    private static final WeakHashMap<BaseFragment, EntryFlow> entryFlows = new WeakHashMap<>();
    private static final WeakHashMap<Activity, EntryFlow> waitingWindows = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Boolean> activityVisibility = new WeakHashMap<>();

    private static void begin(BaseFragment host, boolean floating) {
        if (host instanceof SplitChatFragment) host = resolve(host);
        if (!entryAvailable(host)) { hint(host, R.string.FG_ChatMode_Unavailable); return; }
        if (host instanceof ChatActivity && ((ChatActivity)host).getChatActivityEnterView() != null
                && ((ChatActivity)host).getChatActivityEnterView().isRecordingAudioVideo()) {
            hint(host, R.string.FG_ChatMode_Recording); return;
        }
        EntryFlow previous = entryFlows.get(host);
        if (previous != null) previous.cancel();
        EntryFlow flow = new EntryFlow(host, floating);
        entryFlows.put(host, flow);
        if (floating && host instanceof ChatActivity) {
            ChatActivity chat = (ChatActivity)host;
            flow.first = new Bundle(chat.getArguments());
            flow.firstDialog = chat.getDialogId(); flow.firstTopic = chat.getTopicId();
            flow.explainFloating(host);
        } else if (!floating) {
            final boolean firstChat = !(host instanceof ChatActivity);
            if (!firstChat) {
                ChatActivity chat = (ChatActivity)host;
                flow.first = new Bundle(chat.getArguments());
                flow.firstDialog = chat.getDialogId(); flow.firstTopic = chat.getTopicId();
            }
            android.content.SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("fg_chat_modes", android.content.Context.MODE_PRIVATE);
            if (prefs.getBoolean("split_intro", false)) flow.pick(host, firstChat);
            else {
                org.telegram.ui.ActionBar.AlertDialog dialog = new org.telegram.ui.ActionBar.AlertDialog.Builder(host.getParentActivity())
                        .setTitle(LocaleController.getString(R.string.FG_ChatMode_Split))
                        .setMessage(LocaleController.getString(R.string.FG_ChatMode_Help))
                        .setPositiveButton(LocaleController.getString(firstChat ? R.string.FG_ChatMode_SelectFirst : R.string.FG_ChatMode_Select), (d, w) -> {
                            if (!flow.valid()) { flow.cancel(); return; }
                            prefs.edit().putBoolean("split_intro", true).apply();
                            flow.continuing = true; flow.pick(flow.source.get(), firstChat);
                        }).setNegativeButton(LocaleController.getString(R.string.Cancel), (d,w) -> flow.cancel()).create();
                if (host.showDialog(dialog, d -> { if (!flow.continuing) flow.cancel(); }) == null) flow.cancel();
            }
        } else flow.pick(host, true);
    }

    private static boolean entryAvailable(BaseFragment host) {
        return host != null && host.getParentActivity() != null && !host.isFinishing()
                && UserConfig.isValidAccount(host.getCurrentAccount()) && unlocked()
                && (!(host instanceof ChatActivity) || ((ChatActivity)host).getChatMode() == 0);
    }

    public static void onActivityVisibilityChanged(Activity activity, boolean resumed, boolean focused) {
        activityVisibility.put(activity, resumed && focused);
        if (!resumed) {
            for (EntryFlow flow : new ArrayList<>(entryFlows.values())) {
                BaseFragment source = flow.source.get();
                if (source == null || source.getParentActivity() == activity) flow.cancel();
            }
        }
        EntryFlow flow = waitingWindows.get(activity);
        if (flow != null) {
            if (!resumed) flow.cancel();
            else if (focused) flow.openWhenReady();
        }
    }

    static boolean activityVisible(Activity activity) {
        Boolean value = activityVisibility.get(activity);
        return value == null ? activity != null && activity.hasWindowFocus() : value;
    }

    private static final class EntryFlow {
        final WeakReference<BaseFragment> source;
        final int account;
        final long owner, sourceDialog, sourceTopic;
        final boolean floating;
        Bundle first;
        long firstDialog, firstTopic;
        boolean continuing, finished, profileRequested;
        WeakReference<Activity> waitingActivity;
        android.view.ViewTreeObserver.OnPreDrawListener drawListener;
        android.view.ViewTreeObserver.OnWindowFocusChangeListener focusListener;

        EntryFlow(BaseFragment host, boolean floating) {
            source = new WeakReference<>(host); account = host.getCurrentAccount();
            owner = UserConfig.getInstance(account).getClientUserId(); this.floating = floating;
            sourceDialog = host instanceof ChatActivity ? ((ChatActivity)host).getDialogId() : 0;
            sourceTopic = host instanceof ChatActivity ? ((ChatActivity)host).getTopicId() : 0;
        }

        boolean valid() {
            BaseFragment host = source.get();
            return !finished && host != null && entryFlows.get(host) == this && entryAvailable(host)
                    && host.getCurrentAccount() == account && UserConfig.getInstance(account).getClientUserId() == owner
                    && (!(host instanceof ChatActivity) || ((ChatActivity)host).getDialogId() == sourceDialog && ((ChatActivity)host).getTopicId() == sourceTopic);
        }

        void cancel() {
            finished = true;
            detachWindow();
            BaseFragment host = source.get();
            if (host != null && entryFlows.get(host) == this) entryFlows.remove(host);
        }

        void pick(BaseFragment presenter, boolean firstChat) {
            if (!valid() || presenter == null) { cancel(); return; }
            Bundle args = new Bundle();
            args.putBoolean("onlySelect", true); args.putInt("dialogsType", 0);
            args.putString("selectAlertString", LocaleController.getString(firstChat ? R.string.FG_ChatMode_SelectFirst : R.string.FG_ChatMode_Select));
            final boolean[] accepted = {false};
            DialogsActivity picker = new DialogsActivity(args) {
                @Override public void onFragmentDestroy() {
                    super.onFragmentDestroy();
                    if (!accepted[0]) EntryFlow.this.cancel();
                }
                @Override public boolean onBackPressed(boolean invoked) {
                    if (invoked) EntryFlow.this.cancel();
                    return super.onBackPressed(invoked);
                }
            };
            picker.setCurrentAccount(account);
            picker.setDelegate((fragment, peers, message, param, notify, date, repeat, topics) -> {
                if (!valid()) { hint(fragment, R.string.FG_ChatMode_Unavailable); cancel(); fragment.finishFragment(); return true; }
                if (peers == null || peers.isEmpty()) return false;
                MessagesStorage.TopicKey peer = peers.get(0);
                Bundle target = arguments(peer.dialogId);
                if (!MessagesController.getInstance(account).checkCanOpenChat(target, fragment)) return false;
                if (firstChat) {
                    first = target; firstDialog = peer.dialogId; firstTopic = peer.topicId;
                    accepted[0] = true;
                    if (floating) explainFloating(fragment);
                    else pick(fragment, false);
                } else {
                    if (peer.dialogId == firstDialog) { hint(fragment, R.string.FG_ChatMode_DifferentChat); return false; }
                    BaseFragment host = source.get();
                    if (host instanceof ChatActivity) ((ChatActivity)host).saveDraft();
                    Binding binding = bindings.get(host);
                    SplitChatFragment existing = binding == null ? null : binding.host.get();
                    if (existing != null) {
                        if (!existing.replacePane(1 - binding.pane, account, target, peer.topicId)) return false;
                        accepted[0] = true; cancel(); fragment.finishFragment();
                    } else {
                        SplitChatFragment split = new SplitChatFragment(account, first, firstTopic, target, peer.topicId);
                        accepted[0] = true;
                        if (!fragment.presentFragment(split, true)) { accepted[0] = false; return false; }
                        cancel();
                    }
                }
                return true;
            });
            if (!presenter.presentFragment(picker, presenter != source.get())) cancel();
        }

        void loadProfile(BaseFragment presenter, TLRPC.User user) {
            boolean[] shown = {false};
            Runnable show = () -> {
                if (shown[0]) return;
                shown[0] = true;
                if (finished || presenter.isFinishing() || presenter.getParentActivity() == null) cancel();
                else explainFloating(presenter);
            };
            MessagesController.getInstance(account).loadFullUser(user, presenter.getClassGuid(), true,
                    full -> AndroidUtilities.runOnUIThread(show, 60));
            AndroidUtilities.runOnUIThread(show, 4000);
        }

        void explainFloating(BaseFragment presenter) {
            if (!valid()) { hint(presenter, R.string.FG_ChatMode_Unavailable); cancel(); return; }
            FloatingChatData.Target target = new FloatingChatData.Target(account, owner, firstDialog, firstTopic);
            if (!profileRequested && android.os.Build.VERSION.SDK_INT >= 26 && firstDialog > 0 && !target.valid()
                    && target.unavailableReason() == R.string.FG_Floating_DataUnavailable) {
                TLRPC.User user = MessagesController.getInstance(account).getUser(firstDialog);
                if (user != null) {
                    profileRequested = true;
                    loadProfile(presenter, user);
                    return;
                }
            }
            int reason = android.os.Build.VERSION.SDK_INT < 26 ? R.string.FG_Floating_AndroidRequired
                    : !target.valid() ? target.unavailableReason() : 0;
            if (reason != 0) {
                org.telegram.ui.ActionBar.AlertDialog dialog = new org.telegram.ui.ActionBar.AlertDialog.Builder(presenter.getParentActivity())
                        .setTitle(LocaleController.getString(R.string.FG_Floating_Title))
                        .setMessage(LocaleController.getString(reason))
                        .setPositiveButton(LocaleController.getString(R.string.FG_ChatMode_ChooseOther), (d,w) -> pick(presenter, true))
                        .setNegativeButton(LocaleController.getString(R.string.Cancel), (d,w) -> { cancel(); if (presenter != source.get()) presenter.finishFragment(); }).create();
                final boolean[] choosing = {false};
                dialog.setPositiveButton(LocaleController.getString(R.string.FG_ChatMode_ChooseOther), (d,w) -> { choosing[0] = true; pick(presenter, true); });
                dialog.setNeutralButton(LocaleController.getString(R.string.FG_Floating_Open), (d,w) -> {
                    choosing[0] = true;
                    if (!valid()) { cancel(); return; }
                    Intent intent = target.mainIntent(presenter.getParentActivity(), 0);
                    if (DialogObject.isEncryptedDialog(firstDialog)) {
                        intent.removeExtra("userId"); intent.removeExtra("chatId");
                        intent.putExtra("encId", DialogObject.getEncryptedChatId(firstDialog));
                    }
                    try { presenter.getParentActivity().startActivity(intent); }
                    catch (RuntimeException e) { hint(presenter, R.string.FG_Floating_StartError); }
                    cancel(); if (presenter != source.get()) presenter.finishFragment();
                });
                if (presenter.showDialog(dialog, d -> { if (!choosing[0]) { cancel(); if (presenter != source.get()) presenter.finishFragment(); } }) == null) cancel();
                return;
            }
            final boolean[] approved = {false};
            org.telegram.ui.ActionBar.AlertDialog dialog = new org.telegram.ui.ActionBar.AlertDialog.Builder(presenter.getParentActivity())
                    .setTitle(target.title())
                    .setMessage(LocaleController.getString(R.string.FG_Floating_Intro))
                    .setPositiveButton(LocaleController.getString(R.string.FG_Floating_Show), (d,w) -> {
                        approved[0] = true;
                        if (!valid()) { hint(presenter, R.string.FG_ChatMode_Unavailable); cancel(); return; }
                        BaseFragment host = source.get();
                        if (host instanceof ChatActivity) ((ChatActivity)host).saveDraft();
                        awaitWindow();
                        if (presenter != host) presenter.finishFragment();
                    })
                    .setNeutralButton(LocaleController.getString(R.string.FG_ChatMode_ChooseOther), (d,w) -> { approved[0] = true; pick(presenter, true); })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), (d,w) -> { cancel(); if (presenter != source.get()) presenter.finishFragment(); }).create();
            if (presenter.showDialog(dialog, d -> { if (!approved[0]) { cancel(); if (presenter != source.get()) presenter.finishFragment(); } }) == null) cancel();
        }

        void awaitWindow() {
            BaseFragment host = source.get();
            if (!valid()) { cancel(); return; }
            Activity activity = host.getParentActivity();
            EntryFlow previous = waitingWindows.get(activity);
            if (previous != null && previous != this) previous.cancel();
            waitingWindows.put(activity, this); waitingActivity = new WeakReference<>(activity);
            android.view.View decor = activity.getWindow().getDecorView();
            drawListener = () -> { openWhenReady(); return true; };
            focusListener = focused -> { if (focused) openWhenReady(); };
            decor.getViewTreeObserver().addOnPreDrawListener(drawListener);
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(focusListener);
            decor.post(this::openWhenReady);
        }

        void openWhenReady() {
            BaseFragment host = source.get();
            Activity activity = waitingActivity == null ? null : waitingActivity.get();
            if (!valid() || activity == null || activity.isFinishing() || activity.isDestroyed()) { cancel(); return; }
            if (!activity.hasWindowFocus() || host.isPaused() || host.getParentLayout() == null
                    || host.getParentLayout().getLastFragment() != host || !activityVisible(activity)) return;
            int a = account; long dialog = firstDialog, topic = firstTopic;
            cancel();
            FloatingChatService.start(activity, a, dialog, topic);
        }

        void detachWindow() {
            Activity activity = waitingActivity == null ? null : waitingActivity.get();
            if (activity != null) {
                if (waitingWindows.get(activity) == this) waitingWindows.remove(activity);
                android.view.ViewTreeObserver observer = activity.getWindow().getDecorView().getViewTreeObserver();
                if (observer.isAlive()) {
                    if (drawListener != null) observer.removeOnPreDrawListener(drawListener);
                    if (focusListener != null) observer.removeOnWindowFocusChangeListener(focusListener);
                }
            }
            waitingActivity = null; drawListener = null; focusListener = null;
        }
    }

    static Bundle arguments(long dialogId) {
        Bundle args = new Bundle();
        if (DialogObject.isEncryptedDialog(dialogId)) args.putInt("enc_id", DialogObject.getEncryptedChatId(dialogId));
        else if (dialogId > 0) args.putLong("user_id", dialogId);
        else args.putLong("chat_id", -dialogId);
        return args;
    }

    static boolean valid(ChatActivity source) {
        return source != null && source.getParentActivity() != null && !source.isFinishing() && source.getChatMode() == 0
                && UserConfig.isValidAccount(source.getCurrentAccount()) && unlocked();
    }

    static void hint(BaseFragment source, int text) {
        if (source != null && source.getContext() != null) BulletinFactory.of(source).createErrorBulletin(LocaleController.getString(text)).show();
    }

    public static void captureActivityResult(Activity activity, int requestCode) {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment != null && bindings.containsKey(fragment) && fragment.getParentActivity() == activity) {
            results.computeIfAbsent(activity, key -> new HashMap<>()).put(requestCode, new WeakReference<>(fragment));
        }
    }

    public static void requestPermissions(BaseFragment fragment, String[] names, int requestCode) {
        Activity activity = fragment == null ? null : fragment.getParentActivity();
        if (activity == null) return;
        if (bindings.containsKey(fragment)) permissions.computeIfAbsent(activity, key -> new HashMap<>()).put(requestCode, new WeakReference<>(fragment));
        ActivityCompat.requestPermissions(activity, names, requestCode);
    }

    public static boolean dispatchActivityResult(Activity activity, int requestCode, int resultCode, Intent data) {
        WeakReference<BaseFragment> ref = take(results, activity, requestCode);
        if (ref == null) return false;
        BaseFragment fragment = ref.get();
        if (fragment != null && !fragment.isFinishing() && bindings.containsKey(fragment)) fragment.onActivityResultFragment(requestCode, resultCode, data);
        return true;
    }

    public static boolean dispatchPermissions(Activity activity, int requestCode, String[] names, int[] grants) {
        WeakReference<BaseFragment> ref = take(permissions, activity, requestCode);
        if (ref == null) return false;
        BaseFragment fragment = ref.get();
        if (fragment != null && !fragment.isFinishing() && bindings.containsKey(fragment)) fragment.onRequestPermissionsResultFragment(requestCode, names, grants);
        return true;
    }

    private static WeakReference<BaseFragment> take(WeakHashMap<Activity, Map<Integer, WeakReference<BaseFragment>>> map, Activity activity, int code) {
        Map<Integer, WeakReference<BaseFragment>> entries = map.get(activity);
        return entries == null ? null : entries.remove(code);
    }

    private static final class Binding {
        final WeakReference<SplitChatFragment> host;
        final int pane;
        Binding(SplitChatFragment host, int pane) { this.host = new WeakReference<>(host); this.pane = pane; }
    }
}
