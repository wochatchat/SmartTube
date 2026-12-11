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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
                syncMessages(adapter, view.getContext(), commentItem);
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

    private void syncMessages(MessagesListAdapter<ChatItemMessage> adapter,
                               android.content.Context context, CommentItem commentItem) {
        List<ChatItemMessage> updatedMessages = ChatItemMessage.fromSplit(context, commentItem);
        if (updatedMessages.isEmpty()) {
            return;
        }
        Set<String> updatedIds = new HashSet<>();
        String commentId = updatedMessages.get(0).getCommentId();
        String focusedId = mFocusedMessage != null ? mFocusedMessage.getId() : null;
        boolean showOriginal = mTranslationManager != null
                && mTranslationManager.isCommentOriginalVisible();

        for (ChatItemMessage updated : updatedMessages) {
            updatedIds.add(updated.getId());
            ChatItemMessage current = findMessageById(adapter, updated.getId());
            if (current != null
                    && Helpers.equals(current.getOriginalMessage(), updated.getOriginalMessage())
                    && Helpers.equals(current.getTranslationSource(), updated.getTranslationSource())) {
                updated.copyTranslationFrom(current);
                updated.retainTranslation(mTranslationManager != null
                        ? mTranslationManager.getConfigurationKey() : null);
            }
            updated.setShowOriginal(showOriginal);
            if (!adapter.update(updated.getId(), updated)) {
                adapter.upsert(updated);
            }
            if (Helpers.equals(focusedId, updated.getId())) {
                mFocusedMessage = updated;
                adapter.setFocusedMessage(updated);
            }
        }

        List<ChatItemMessage> staleMessages = new ArrayList<>();
        for (ChatItemMessage current : adapter.getMessages()) {
            if (Helpers.equals(commentId, current.getCommentId())
                    && !updatedIds.contains(current.getId())) {
                staleMessages.add(current);
            }
        }
        adapter.delete(staleMessages);
        if (mFocusedMessage != null && findMessageById(adapter, mFocusedMessage.getId()) == null) {
            ChatItemMessage replacement = updatedMessages.get(0);
            if (IMessage.checkMessage(replacement)) {
                mFocusedMessage = replacement;
                adapter.setFocusedMessage(replacement);
            }
        }
        requestFocusedTranslations(adapter, mFocusedMessage);
    }

    private void requestTranslation(MessagesListAdapter<ChatItemMessage> adapter,
                                     ChatItemMessage message, int priority) {
        if (mTranslationManager == null || !mTranslationManager.isEnabled()
                || message.getTranslationSource() == null
                || message.getTranslationSource().trim().isEmpty()) {
            return;
        }
        final String commentId = message.getCommentId();
        final String original = message.getTranslationSource();
        final String configuration = mTranslationManager.getConfigurationKey();
        mTranslationManager.translate(original, priority, (source, translated, fromCache) -> {
            if (mViewDestroyed || mMessagesAdapter != adapter
                    || !configuration.equals(mTranslationManager.getConfigurationKey())
                    || !original.equals(source) || original.equals(translated)) {
                return;
            }
            applyTranslation(adapter, commentId, original, translated);
        });
    }

    private void applyTranslation(MessagesListAdapter<ChatItemMessage> adapter,
                                   String commentId, String source, String translated) {
        List<ChatItemMessage> messages = findMessages(adapter, commentId, source);
        if (messages.isEmpty()) {
            return;
        }
        List<String> translatedParts = ChatItemMessage.splitTranslatedMessage(
                translated, messages.get(0).getTranslationPartLengths());
        String focusedId = mFocusedMessage != null ? mFocusedMessage.getId() : null;
        for (ChatItemMessage message : messages) {
            int partIndex = message.getTranslationPartIndex();
            if (partIndex < 0 || partIndex >= translatedParts.size()) {
                continue;
            }
            message.setTranslatedMessage(ChatItemMessage.decoratePart(
                    translatedParts.get(partIndex), partIndex, translatedParts.size()),
                    mTranslationManager.getConfigurationKey());
            if (adapter.update(message.getId(), message)
                    && Helpers.equals(focusedId, message.getId())) {
                mFocusedMessage = message;
                adapter.setFocusedMessage(message);
            }
        }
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

        Set<String> requestedComments = new HashSet<>();
        requestTranslationOnce(adapter, focusedMessage,
                TranslationManager.PRIORITY_INTERACTIVE, requestedComments);
        if (focusedIndex < 0) {
            return;
        }

        int first = Math.max(0, focusedIndex - TRANSLATION_PREFETCH_RADIUS);
        int last = Math.min(messages.size() - 1, focusedIndex + TRANSLATION_PREFETCH_RADIUS);
        for (int i = first; i <= last; i++) {
            if (i == focusedIndex) {
                continue;
            }
            requestTranslationOnce(adapter, messages.get(i),
                    TranslationManager.PRIORITY_PREFETCH, requestedComments);
        }
    }

    private void requestTranslationOnce(MessagesListAdapter<ChatItemMessage> adapter,
                                         ChatItemMessage message, int priority,
                                         Set<String> requestedComments) {
        String key = message.getCommentId() != null
                ? message.getCommentId() : message.getId();
        if (requestedComments.add(key)) {
            requestTranslation(adapter, message, priority);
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

    private ChatItemMessage findMessageById(MessagesListAdapter<ChatItemMessage> adapter,
                                            String messageId) {
        for (ChatItemMessage current : adapter.getMessages()) {
            if (Helpers.equals(messageId, current.getId())) {
                return current;
            }
        }
        return null;
    }

    private List<ChatItemMessage> findMessages(MessagesListAdapter<ChatItemMessage> adapter,
                                               String commentId, String source) {
        List<ChatItemMessage> result = new ArrayList<>();
        for (ChatItemMessage current : adapter.getMessages()) {
            if (Helpers.equals(commentId, current.getCommentId())
                    && Helpers.equals(source, current.getTranslationSource())) {
                result.add(current);
            }
        }
        return result;
    }

    private void refreshTranslations() {
        if (mViewDestroyed || mMessagesAdapter == null || mTranslationManager == null) {
            return;
        }
        boolean enabled = mTranslationManager.isEnabled();
        boolean showOriginal = mTranslationManager.isCommentOriginalVisible();
        for (ChatItemMessage message : mMessagesAdapter.getMessages()) {
            message.setShowOriginal(showOriginal);
            message.retainTranslation(mTranslationManager.getConfigurationKey());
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
