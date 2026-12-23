/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarLayout;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Forum.ForumUtilities;
import org.telegram.ui.LaunchActivity;

public final class SplitChatFragment extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private final Pane[] panes = new Pane[2];
    private final boolean[] contentVisible = new boolean[2];
    private final Set<Integer> observedAccounts = new HashSet<>();
    private SplitChatHostView hostView;
    private int active;
    private final ArrayList<BaseFragment> bound = new ArrayList<>();
    private boolean resumed, initialized;
    private long inputGeneration;

    public SplitChatFragment(int account, Bundle first, long firstTopic, Bundle second, long secondTopic) {
        this(initialArgs(account, first, firstTopic, second, secondTopic));
    }

    public SplitChatFragment(Bundle args) {
        super(args);
        active = args.getInt("active", 0) == 1 ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            Bundle saved = args.getBundle("pane" + i);
            panes[i] = new Pane(saved == null ? new Bundle() : saved);
        }
    }

    private static Bundle initialArgs(int account, Bundle first, long firstTopic, Bundle second, long secondTopic) {
        Bundle args = new Bundle();
        args.putBundle("pane0", paneArgs(account, first, firstTopic));
        args.putBundle("pane1", paneArgs(account, second, secondTopic));
        return args;
    }

    private static Bundle paneArgs(int account, Bundle args, long topic) {
        Bundle saved = new Bundle();
        saved.putInt("account", account);
        saved.putLong("owner", UserConfig.getInstance(account).getClientUserId());
        saved.putBundle("chat", new Bundle(args));
        saved.putLong("topic", topic);
        return saved;
    }

    @Override public boolean onFragmentCreate() {
        if (initialized) return true;
        if (!super.onFragmentCreate() || !validAccounts()) return false;
        for (Pane pane : panes) {
            if (!pane.valid()) return false;
            if (observedAccounts.add(pane.account)) NotificationCenter.getInstance(pane.account).addObserver(this, NotificationCenter.appDidLogout);
        }
        initialized = true;
        return true;
    }

    @Override public View createView(Context context) {
        actionBar.setAddToContainer(false);
        actionBar.setVisibility(View.GONE);
        hasOwnBackground = true;
        hostView = new SplitChatHostView(context, this);
        hostView.setRatio(arguments.getFloat("ratio", .5f));
        fragmentView = hostView;
        for (int i = 0; i < 2; i++) {
            final int index = i;
            Pane pane = panes[i];
            if (pane.layout == null) {
                pane.layout = new ActionBarLayout(context, false) {
                    @Override public boolean presentFragment(BaseFragment fragment) {
                        prepare(fragment, paneIndex(pane));
                        return super.presentFragment(fragment);
                    }
                    @Override public boolean presentFragment(INavigationLayout.NavigationParams params) {
                        prepare(params.fragment, paneIndex(pane));
                        return super.presentFragment(params);
                    }
                };
                pane.layout.setInBubbleMode(true);
                pane.layout.setRemoveActionBarExtraHeight(true);
                pane.layout.setFragmentStack(pane.stack);
                pane.layout.setDelegate(new INavigationLayout.INavigationLayoutDelegate() {
                    @Override public boolean needPresentFragment(INavigationLayout layout, INavigationLayout.NavigationParams params) {
                        return accept(params.fragment, paneIndex(pane));
                    }
                    @Override public boolean needAddFragmentToStack(BaseFragment fragment, INavigationLayout layout) {
                        return accept(fragment, paneIndex(pane));
                    }
                    @Override public boolean needCloseLastFragment(INavigationLayout layout) {
                        if (pane.stack.size() <= 1) { collapse(paneIndex(pane)); return false; }
                        return true;
                    }
                });
                pane.layout.setFragmentStackChangedListener(this::sync);
                restoreStack(pane, i);
            }
        }
        for (Pane pane : panes) {
            if (pane.viewport == null) pane.viewport = new SplitChatPaneView(context);
            pane.viewport.setContent(pane.layout.getView());
        }
        hostView.setPanes(panes[0].viewport, panes[1].viewport);
        if (context instanceof LaunchActivity) hostView.attachInsetsProvider(((LaunchActivity)context).getRootAnimatedInsetsListener());
        sync();
        return fragmentView;
    }

    private int paneIndex(Pane pane) { return panes[0] == pane ? 0 : 1; }

    private void prepare(BaseFragment fragment, int index) {
        if (fragment == null) return;
        if (fragment.getFragmentView() == null) fragment.setCurrentAccount(panes[index].account);
        ChatModes.bind(fragment, this, index);
        if (!bound.contains(fragment)) bound.add(fragment);
    }

    private boolean accept(BaseFragment fragment, int index) {
        if (!panes[index].valid()) return false;
        prepare(fragment, index);
        if (fragment instanceof ChatActivity) {
            ChatActivity other = rootChat(panes[1 - index]);
            Bundle args = fragment.getArguments();
            long did = args == null ? 0 : args.getInt("enc_id", 0) != 0 ? org.telegram.messenger.DialogObject.makeEncryptedDialogId(args.getInt("enc_id")) : args.getLong("user_id", -args.getLong("chat_id", 0));
            if (other != null && panes[index].account == panes[1 - index].account && did != 0 && other.getDialogId() == did) {
                ChatModes.unbind(fragment);
                activate(1 - index);
                return false;
            }
        }
        return true;
    }

    private ChatActivity createChat(Pane pane, Bundle args, long topicId) {
        ChatActivity chat;
        if (topicId > 0 && args.getLong("chat_id", 0) <= 0) return null;
        if (topicId > 0 && args.getLong("chat_id", 0) > 0) {
            TLRPC.TL_forumTopic topic = MessagesController.getInstance(pane.account).getTopicsController().findTopic(args.getLong("chat_id"), topicId);
            BaseFragment accountContext = new BaseFragment() {};
            accountContext.setCurrentAccount(pane.account);
            chat = ForumUtilities.getChatActivityForTopic(accountContext, args.getLong("chat_id"), topic, 0, new Bundle(args));
            if (chat == null) return null;
        } else {
            chat = new ChatActivity(new Bundle(args));
        }
        chat.setCurrentAccount(pane.account);
        chat.setInBubbleMode(true);
        return chat;
    }

    private void restoreStack(Pane pane, int index) {
        ArrayList<Bundle> saved = pane.saved.getParcelableArrayList("stack");
        if (saved != null) {
            for (Bundle entry : saved) {
                try {
                    String name = entry.getString("class", "");
                    BaseFragment fragment;
                    if (name.equals(ChatActivity.class.getName())) fragment = createChat(pane, entry.getBundle("args"), entry.getLong("topic"));
                    else if (name.startsWith("org.telegram.ui.") || name.startsWith("com.th3nekit.finegram.")) {
                        Class<?> type = Class.forName(name);
                        try { fragment = (BaseFragment) type.getConstructor(Bundle.class).newInstance(entry.getBundle("args")); }
                        catch (NoSuchMethodException e) { fragment = (BaseFragment) type.getConstructor().newInstance(); }
                    } else continue;
                    if (fragment == null) continue;
                    prepare(fragment, index);
                    if (pane.layout.addFragmentToStack(fragment)) fragment.restoreSelfArgs(savedBundle(entry, "self"));
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
        }
        if (pane.stack.isEmpty()) {
            ChatActivity chat = createChat(pane, savedBundle(pane.saved, "chat"), pane.saved.getLong("topic"));
            if (chat != null) pane.layout.presentFragment(chat);
            else AndroidUtilities.runOnUIThread(() -> { ChatModes.hint(this, R.string.FG_ChatMode_Unavailable); finishFragment(); });
        } else pane.layout.showLastFragment();
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        inputGeneration++;
        if (!validAccounts()) { finishFragment(); return; }
        sync();
        for (Pane pane : panes) if (pane.layout != null) pane.layout.onResume();
        sync();
    }

    @Override public void onPause() {
        saveSelfArgs(new Bundle());
        resumed = false;
        inputGeneration++;
        sync();
        for (Pane pane : panes) if (pane.layout != null) pane.layout.onPause();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        resumed = false;
        sync();
        for (Pane pane : panes) {
            ArrayList<BaseFragment> removed = new ArrayList<>(pane.stack);
            if (pane.layout != null) pane.layout.removeAllFragments();
            for (BaseFragment fragment : removed) ChatModes.unbind(fragment);
            pane.layout = null;
        }
        for (BaseFragment fragment : bound) ChatModes.unbind(fragment);
        bound.clear();
        if (hostView != null) hostView.attachInsetsProvider(null);
        for (int account : observedAccounts) NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.appDidLogout);
        observedAccounts.clear(); initialized = false;
        super.onFragmentDestroy();
    }

    private static Bundle savedBundle(Bundle parent, String key) {
        Bundle value = parent.getBundle(key);
        return value == null ? new Bundle() : value;
    }

    public BaseFragment activeFragment() { return panes[active].layout == null ? null : panes[active].layout.getSafeLastFragment(); }
    int activePane() { return active; }
    long inputGeneration() { return inputGeneration; }
    @Override public boolean isSupportEdgeToEdge() { return true; }
    long owner(int pane) { return panes[pane].owner; }
    boolean isInputOwner(int pane) { return pane == active; }
    boolean isSelectedInput(int pane, BaseFragment fragment) { return pane == active && panes[pane].valid() && panes[pane].layout != null && panes[pane].layout.getLastFragment() == fragment; }
    boolean isContentVisible(int pane) { return contentVisible[pane]; }
    boolean isPaneResumed(int pane, BaseFragment fragment) {
        return resumed && panes[pane].valid() && panes[pane].layout != null && panes[pane].layout.getLastFragment() == fragment;
    }

    void setContentVisibility(boolean first, boolean second) {
        if (contentVisible[0] == first && contentVisible[1] == second) return;
        contentVisible[0] = first; contentVisible[1] = second; sync();
    }

    public boolean activate(int pane) {
        if (active == pane) return true;
        BaseFragment previous = activeFragment();
        if (previous instanceof ChatActivity) {
            ChatActivity chat = (ChatActivity) previous;
            if (chat.getChatActivityEnterView() != null && chat.getChatActivityEnterView().isRecordingAudioVideo()) {
                ChatModes.hint(chat, R.string.FG_ChatMode_Recording); return false;
            }
            chat.saveDraft();
            org.telegram.messenger.MediaController.getInstance().stopRaiseToEarSensors(chat, true, false);
        }
        active = pane;
        inputGeneration++;
        sync();
        if (activeFragment() instanceof ChatActivity && resumed) org.telegram.messenger.MediaController.getInstance().startRaiseToEarSensors((ChatActivity)activeFragment());
        if (hostView != null) hostView.requestLayout();
        return true;
    }

    @Override public boolean isLightStatusBar() {
        return androidx.core.graphics.ColorUtils.calculateLuminance(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundGray)) > 0.7f;
    }

    private void sync() {
        if (hostView != null) hostView.updateControls(active);
        for (BaseFragment fragment : new ArrayList<>(bound)) {
            if (fragment.isFinishing()) { ChatModes.unbind(fragment); bound.remove(fragment); }
        }
        for (int i = 0; i < 2; i++) {
            Pane pane = panes[i];
            for (BaseFragment fragment : new ArrayList<>(pane.stack)) {
                ChatModes.refresh(fragment);
                if (fragment instanceof ChatActivity) {
                    ChatActivity chat = (ChatActivity)fragment;
                    if (chat.getChatActivityEnterView() != null) chat.getChatActivityEnterView().setPaneInputActive(ChatModes.isInputPane(chat));
                }
            }
        }
        Set<Integer> accounts = new HashSet<>();
        for (Pane pane : panes) accounts.add(pane.account);
        BaseFragment current = activeFragment();
        for (int account : accounts) {
            ChatActivity chat = resumed && contentVisible[active] && current instanceof ChatActivity && current.getCurrentAccount() == account ? (ChatActivity)current : null;
            org.telegram.messenger.AccountInstance.getInstance(account).getNotificationsController().setOpenedDialogId(chat == null ? 0 : chat.getDialogId(), chat == null ? 0 : chat.getTopicId());
        }
    }

    boolean replacePane(int index, int account, Bundle args, long topic) {
        Pane prepared = new Pane(paneArgs(account, args, topic));
        ChatActivity next = createChat(prepared, args, topic);
        if (next == null) { ChatModes.hint(this, R.string.FG_ChatMode_Unavailable); return false; }
        if (!activate(index)) return false;
        Pane pane = panes[index];
        for (BaseFragment fragment : pane.stack) if (fragment instanceof ChatActivity) ((ChatActivity)fragment).saveDraft();
        ArrayList<BaseFragment> removed = new ArrayList<>(pane.stack);
        pane.layout.removeAllFragments();
        for (BaseFragment fragment : removed) ChatModes.unbind(fragment);
        pane.account = account; pane.owner = UserConfig.getInstance(account).getClientUserId(); pane.saved = paneArgs(account, args, topic);
        pane.layout.presentFragment(next);
        sync();
        return true;
    }

    void showPaneMenu() {
        if (getParentActivity() == null || !resumed) return;
        new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.FG_ChatMode_Split))
                .setItems(new CharSequence[]{LocaleController.getString(R.string.FG_ChatMode_Swap),
                        LocaleController.getString(R.string.FG_ChatMode_Balance), LocaleController.getString(R.string.FG_ChatMode_Replace),
                        LocaleController.getString(R.string.FG_ChatMode_CloseTop), LocaleController.getString(R.string.FG_ChatMode_CloseBottom)}, (dialog, which) -> {
                    if (!resumed || !validAccounts()) return;
                    if (which == 0) {
                        Pane first = panes[0]; panes[0] = panes[1]; panes[1] = first; active = 1 - active;
                        for (int i = 0; i < 2; i++) for (BaseFragment fragment : panes[i].stack) ChatModes.bind(fragment, this, i);
                        hostView.stopResize(); hostView.setRatio(1 - hostView.getRatio());
                        hostView.setPanes(panes[0].viewport, panes[1].viewport); sync();
                    } else if (which == 1) hostView.balance();
                    else if (which == 2) {
                        BaseFragment current = activeFragment();
                        if (current instanceof ChatActivity) ChatModes.openSplit((ChatActivity)current);
                        else ChatModes.hint(this, R.string.FG_ChatMode_ReturnToChat);
                    } else collapse(which - 3);
                }).show();
    }

    private void collapse(int closed) {
        BaseFragment selected = activeFragment();
        if (selected instanceof ChatActivity && ((ChatActivity)selected).getChatActivityEnterView() != null && ((ChatActivity)selected).getChatActivityEnterView().isRecordingAudioVideo()) {
            ChatModes.hint(selected, R.string.FG_ChatMode_Recording); return;
        }
        if (!activate(closed)) return;
        Pane remaining = panes[1 - closed];
        ChatActivity chat = rootChat(remaining);
        if (chat == null || getParentLayout() == null) { finishFragment(); return; }
        chat.saveDraft();
        for (Pane pane : panes) for (BaseFragment fragment : pane.stack) if (fragment instanceof ChatActivity) ((ChatActivity)fragment).saveDraft();
        ChatActivity next = createChat(remaining, snapshotChatArgs(chat), chat.getTopicId());
        if (next != null) getParentLayout().presentFragment(next, true);
    }

    private ChatActivity rootChat(Pane pane) {
        for (BaseFragment fragment : pane.stack) if (fragment instanceof ChatActivity) return (ChatActivity)fragment;
        return null;
    }

    @Override public boolean onBackPressed(boolean invoked) {
        BaseFragment fragment = activeFragment();
        if (fragment == null) return true;
        if (!fragment.onBackPressed(invoked)) return false;
        if (invoked) {
            if (panes[active].stack.size() > 1) panes[active].layout.onBackPressed();
            else collapse(active);
        }
        return false;
    }

    @Override public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        BaseFragment fragment = activeFragment(); if (fragment != null) fragment.onActivityResultFragment(requestCode, resultCode, data);
    }
    @Override public void onRequestPermissionsResultFragment(int code, String[] names, int[] grants) {
        BaseFragment fragment = activeFragment(); if (fragment != null) fragment.onRequestPermissionsResultFragment(code, names, grants);
    }
    @Override public void onUserLeaveHint() { for (Pane pane : panes) if (pane.layout != null) pane.layout.onUserLeaveHint(); }
    @Override public void onLowMemory() { for (Pane pane : panes) if (pane.layout != null) pane.layout.onLowMemory(); }

    @Override public void saveSelfArgs(Bundle out) {
        if (hostView != null) arguments.putFloat("ratio", hostView.getRatio());
        arguments.putInt("active", active);
        for (int i = 0; i < 2; i++) {
            Pane pane = panes[i];
            ArrayList<Bundle> stack = new ArrayList<>();
            for (BaseFragment fragment : pane.stack) {
                Bundle entry = new Bundle(); entry.putString("class", fragment.getClass().getName());
                entry.putBundle("args", fragment instanceof ChatActivity ? snapshotChatArgs((ChatActivity)fragment) : fragment.getArguments() == null ? new Bundle() : new Bundle(fragment.getArguments()));
                Bundle self = new Bundle(); fragment.saveSelfArgs(self); entry.putBundle("self", self);
                if (fragment instanceof ChatActivity) { ((ChatActivity)fragment).saveDraft(); entry.putLong("topic", ((ChatActivity)fragment).getTopicId()); }
                stack.add(entry);
            }
            pane.saved.putParcelableArrayList("stack", stack); arguments.putBundle("pane" + i, pane.saved);
        }
        out.putBundle("split_chat", new Bundle(arguments));
    }

    private static Bundle snapshotChatArgs(ChatActivity chat) {
        Bundle args = new Bundle(chat.getArguments());
        if (chat.getChatListView() != null && chat.getChatListView().getLayoutManager() != null) args.putParcelable("fg_split_scroll_state", chat.getChatListView().getLayoutManager().onSaveInstanceState());
        return args;
    }

    private boolean validAccounts() { return panes[0].valid() && panes[1].valid(); }
    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appDidLogout) { resumed = false; sync(); finishFragment(); }
    }

    private static final class Pane {
        int account;
        long owner;
        Bundle saved;
        final ArrayList<BaseFragment> stack = new ArrayList<>();
        INavigationLayout layout;
        SplitChatPaneView viewport;
        Pane(Bundle saved) { this.saved = saved; account = saved.getInt("account", UserConfig.selectedAccount); owner = saved.getLong("owner"); }
        boolean valid() { return UserConfig.isValidAccount(account) && owner != 0 && UserConfig.getInstance(account).getClientUserId() == owner; }
    }
}
