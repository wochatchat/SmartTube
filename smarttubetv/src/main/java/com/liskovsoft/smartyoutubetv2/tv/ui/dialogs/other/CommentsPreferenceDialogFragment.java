package com.liskovsoft.smartyoutubetv2.tv.ui.dialogs.other;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.preference.DialogPreference;
import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver.Backup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver.Callback;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.common.translation.TranslationManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.preference.LeanbackPreferenceDialogFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.chat.ChatItemMessage;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;
import com.stfalcon.chatkit.commons.models.IMessage;
import com.stfalcon.chatkit.messages.MessagesList;
import com.stfalcon.chatkit.messages.MessagesListAdapter;

import java.util.List;

public class CommentsPreferenceDialogFragment extends LeanbackPreferenceDialogFragment {
    private static final String SENDER_ID = CommentsPreferenceDialogFragment.class.getSimpleName();
    private static final int TRANSLATION_PREFETCH_RADIUS = 2;
    private boolean mIsTransparent;
    private CommentsReceiver mCommentsReceiver;
    private CharSequence mDialogTitle;
    private CommentGroup mCurrentGroup;
    private List<ChatItemMessage> mBackupMessages;
    private ChatItemMessage mFocusedMessage;
    private TranslationManager mTranslationManager;
    private MessagesListAdapter<ChatItemMessage> mMessagesAdapter;
    private final TranslationManager.SettingsListener mTranslationSettingsListener = this::refreshTranslations;
    private boolean mViewDestroyed;

    private static class CommentsBackup implements Backup {
        public CommentsBackup(List<ChatItemMessage> backupMessages, ChatItemMessage focusedMessage, CommentGroup currentGroup) {
            this.backupMessages = backupMessages;
            this.focusedMessage = focusedMessage;
            this.currentGroup = currentGroup;
        }

        public final List<ChatItemMessage> backupMessages;
        public final ChatItemMessage focusedMessage;
        public final CommentGroup currentGroup;
    }

    public static CommentsPreferenceDialogFragment newInstance(CommentsReceiver commentsReceiver, String key) {
        final Bundle args = new Bundle(1);
        args.putString(ARG_KEY, key);

        final CommentsPreferenceDialogFragment
                fragment = new CommentsPreferenceDialogFragment();
        fragment.setArguments(args);
        fragment.mCommentsReceiver = commentsReceiver;

        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState == null) {
            final DialogPreference preference = getPreference();
            mDialogTitle = preference.getDialogTitle();
        }
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        final View view = inflater.inflate(R.layout.chat_preference_fragment, container,
                false);

        final CharSequence title = mDialogTitle;
        if (!TextUtils.isEmpty(title)) {
            final TextView titleView = (TextView) view.findViewById(R.id.decor_title);
            titleView.setText(title);
        }

        if (mCommentsReceiver == null) {
            return view;
        }
        mViewDestroyed = false;
        mTranslationManager = TranslationManager.instance(view.getContext());
        mTranslationManager.addSettingsListener(mTranslationSettingsListener);

        MessagesList messagesList = (MessagesList) view.findViewById(R.id.messagesList);
        MessagesListAdapter<ChatItemMessage> adapter = new MessagesListAdapter<>(SENDER_ID, (imageView, url, payload) ->
                Glide.with(view.getContext())
                    .load(url)
                    .apply(ViewUtil.glideOptions())
                    .circleCrop() // resize image
                    .into(imageView));
        mMessagesAdapter = adapter;
        adapter.setLoadMoreListener((page, totalItemsCount) -> mCommentsReceiver.onLoadMore(mCurrentGroup));
        adapter.setOnMessageViewClickListener((v, message) -> mCommentsReceiver.onCommentClicked(message.getCommentItem()));
        adapter.setOnMessageViewLongClickListener((v, message) -> mCommentsReceiver.onCommentLongClicked(message.getCommentItem()));
        adapter.setOnMessageViewFocusListener((view1, message) -> {
            mFocusedMessage = message;
            requestFocusedTranslations(adapter, message);
        });
        messagesList.setAdapter(adapter);
        messagesList.requestFocus(); // hold focus even when there's no messages
        adapter.enableStackFromEnd(true);
        adapter.setLoadingMessage(mCommentsReceiver.getLoadingMessage());

        mCommentsReceiver.setCallback(new Callback() {
            @Override
            public void onCommentGroup(CommentGroup commentGroup) {
                if (commentGroup == null || commentGroup.getComments() == null) {
                    adapter.setLoadingMessage(mCommentsReceiver.getErrorMessage());
                    return;
                }

                for (CommentItem commentItem : commentGroup.getComments()) {
                    if (ChatItemMessage.shouldSplit(commentItem)) {
                        List<ChatItemMessage> split = ChatItemMessage.fromSplit(view.getContext(), commentItem);
                        for (ChatItemMessage splitItem : split) {
                            appendMessage(adapter, splitItem);
                        }
                    } else {
                        appendMessage(adapter, ChatItemMessage.from(view.getContext(), commentItem));
                    }
                }
                if (adapter.getMessagesCount() == 0) { // No comments under the video
                    adapter.setLoadingMessage(mCommentsReceiver.getErrorMessage());
                }
                if (mCurrentGroup == null || mCurrentGroup.getNextCommentsKey() == null) {
                    adapter.scrollToTop();
                }
                mCurrentGroup = commentGroup;

                // Fix small replies list that can be continued (Show more replies link).
                // On the such list 'onLoadMore' isn't called.
                if (adapter.getItemCount() <= 10 && mCurrentGroup.getNextCommentsKey() != null) {
                    mCommentsReceiver.onLoadMore(mCurrentGroup);
                }
                requestFocusedTranslations(adapter, mFocusedMessage);
            }

            @Override
            public void onBackup(Backup backup) {
                mBackupMessages = ((CommentsBackup) backup).backupMessages;
                mFocusedMessage = ((CommentsBackup) backup).focusedMessage;
                mCurrentGroup = ((CommentsBackup) backup).currentGroup;
                adapter.addToEnd(mBackupMessages, false);
                adapter.setFocusedMessage(mFocusedMessage);
                if (adapter.getMessagesCount() == 0) { // No comments under the video
                    adapter.setLoadingMessage(mCommentsReceiver.getErrorMessage());
                }
                adapter.scrollToPosition(adapter.getMessagePosition(mFocusedMessage));
            }

            @Override
            public void onSync(CommentItem commentItem) {
                syncMessage(adapter, ChatItemMessage.from(view.getContext(), commentItem));
            }
        });

        if (mBackupMessages == null) {
            mCommentsReceiver.onStart();
        } else {
            adapter.addToEnd(mBackupMessages, false);
            adapter.setFocusedMessage(mFocusedMessage);
        }
        refreshTranslations();

        if (mIsTransparent) {
            // Enable transparent shadow outline on parent (R.id.settings_preference_fragment_container)
            ViewUtil.enableTransparentDialog(getActivity(), getParentFragment().getView());
            // Enable transparency on child fragment itself (isn't attached to parent yet)
            ViewUtil.enableTransparentDialog(getActivity(), view);
        }

        if (PlayerTweaksData.instance(getActivity()).isCommentsPlacedLeft()) {
            ViewUtil.enableLeftDialog(getActivity(), container);
        }

        return view;
    }

    private void appendMessage(MessagesListAdapter<ChatItemMessage> adapter, ChatItemMessage message) {
        adapter.addToStart(message, false);

        if (mFocusedMessage == null && IMessage.checkMessage(message)) {
            mFocusedMessage = message;
            adapter.setFocusedMessage(message);
            requestFocusedTranslations(adapter, message);
        }
    }

    private void syncMessage(MessagesListAdapter<ChatItemMessage> adapter, ChatItemMessage message) {
        ChatItemMessage current = findMessage(adapter, message.getId(), message.getOriginalMessage());
        if (current != null) {
            message.copyTranslationFrom(current);
        }
        if (mTranslationManager != null) {
            message.setShowOriginal(mTranslationManager.isCommentOriginalVisible());
        }
        adapter.update(message);

        if ((mFocusedMessage == null || Helpers.equals(mFocusedMessage.getId(), message.getId())) && IMessage.checkMessage(message)) {
            mFocusedMessage = message;
            adapter.setFocusedMessage(message);
        }
        requestFocusedTranslations(adapter, mFocusedMessage);
    }

    private void requestTranslation(MessagesListAdapter<ChatItemMessage> adapter,
                                    ChatItemMessage message, int priority) {
        if (mTranslationManager == null || !mTranslationManager.isEnabled()
                || message.getOriginalMessage() == null || message.getOriginalMessage().trim().isEmpty()) {
            return;
        }
        final String messageId = message.getId();
        final String original = message.getOriginalMessage();
        final String configuration = mTranslationManager.getConfigurationKey();
        mTranslationManager.translate(original, priority, (source, translated, fromCache) -> {
            if (mViewDestroyed || !configuration.equals(mTranslationManager.getConfigurationKey())
                    || !original.equals(source) || original.equals(translated)) {
                return;
            }
            ChatItemMessage current = findMessage(adapter, messageId, original);
            if (current == null) {
                return;
            }
            current.setTranslatedMessage(translated);
            if (adapter.update(messageId, current)
                    && mFocusedMessage != null && Helpers.equals(mFocusedMessage.getId(), messageId)) {
                mFocusedMessage = current;
                adapter.setFocusedMessage(current);
            }
        });
    }

    private void requestFocusedTranslations(MessagesListAdapter<ChatItemMessage> adapter,
                                             ChatItemMessage focusedMessage) {
        if (focusedMessage == null || mTranslationManager == null
                || !mTranslationManager.isEnabled()) {
            return;
        }
        List<ChatItemMessage> messages = adapter.getMessages();
        int focusedIndex = messages.indexOf(focusedMessage);
        if (focusedIndex < 0) {
            focusedIndex = findMessageIndex(messages, focusedMessage.getId());
        }
        if (focusedIndex < 0) {
            requestTranslation(adapter, focusedMessage, TranslationManager.PRIORITY_INTERACTIVE);
            return;
        }
        int first = Math.max(0, focusedIndex - TRANSLATION_PREFETCH_RADIUS);
        int last = Math.min(messages.size() - 1, focusedIndex + TRANSLATION_PREFETCH_RADIUS);
        for (int i = first; i <= last; i++) {
            requestTranslation(adapter, messages.get(i),
                    i == focusedIndex ? TranslationManager.PRIORITY_INTERACTIVE
                            : TranslationManager.PRIORITY_PREFETCH);
        }
    }

    private static int findMessageIndex(List<ChatItemMessage> messages, String messageId) {
        for (int i = 0; i < messages.size(); i++) {
            if (Helpers.equals(messageId, messages.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }

    private ChatItemMessage findMessage(MessagesListAdapter<ChatItemMessage> adapter,
                                        String messageId, String original) {
        for (ChatItemMessage current : adapter.getMessages()) {
            if (Helpers.equals(messageId, current.getId())
                    && Helpers.equals(original, current.getOriginalMessage())) {
                return current;
            }
        }
        return null;
    }

    private void refreshTranslations() {
        if (mViewDestroyed || mMessagesAdapter == null || mTranslationManager == null) {
            return;
        }
        boolean enabled = mTranslationManager.isEnabled();
        boolean showOriginal = mTranslationManager.isCommentOriginalVisible();
        for (ChatItemMessage message : mMessagesAdapter.getMessages()) {
            message.setShowOriginal(showOriginal);
            message.setTranslatedMessage(null);
            mMessagesAdapter.update(message);
        }
        if (enabled) {
            requestFocusedTranslations(mMessagesAdapter, mFocusedMessage);
        }
    }

    public void enableTransparent(boolean enable) {
        mIsTransparent = enable;
    }

    @Override
    public void onDestroyView() {
        mViewDestroyed = true;
        if (mTranslationManager != null) {
            mTranslationManager.removeSettingsListener(mTranslationSettingsListener);
        }
        backupMessages();
        mMessagesAdapter = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mCommentsReceiver != null) {
            mCommentsReceiver.onFinish(new CommentsBackup(mBackupMessages, mFocusedMessage, mCurrentGroup));
        }
    }

    private void backupMessages() {
        if (mMessagesAdapter != null) {
            mBackupMessages = mMessagesAdapter.getMessages();
            return;
        }
        View view = getView();
        if (view == null) {
            return;
        }
        MessagesList messagesList = (MessagesList) view.findViewById(R.id.messagesList);
        MessagesListAdapter<ChatItemMessage> adapter = (MessagesListAdapter<ChatItemMessage>) messagesList.getAdapter();
        if (adapter != null) {
            mBackupMessages = adapter.getMessages();
        }
    }
}
