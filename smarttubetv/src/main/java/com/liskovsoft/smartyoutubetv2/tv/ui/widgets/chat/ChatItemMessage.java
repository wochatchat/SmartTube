package com.liskovsoft.smartyoutubetv2.tv.ui.widgets.chat;

import android.content.Context;
import android.text.TextUtils;

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.translation.TranslationManager;
import com.liskovsoft.smartyoutubetv2.common.translation.TranslationTextSplitter;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.googlecommon.common.helpers.ServiceHelper;
import com.stfalcon.chatkit.commons.models.IMessage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

public class ChatItemMessage implements IMessage {
    private static final int MAX_LENGTH = 700;
    private static final int LINE_LENGTH = 30;
    private String mId;
    private String mCommentId;
    private CharSequence mText;
    private ChatItemAuthor mAuthor;
    private Date mCreatedAt;
    private CommentItem mCommentItem;
    private CharSequence mHeader;
    private String mOriginalMessage;
    private String mTranslationSource;
    private String mTranslatedMessage;
    private String mTranslationConfiguration;
    private int mTranslationPartIndex;
    private int[] mTranslationPartLengths = new int[]{0};
    private boolean mShowOriginal;

    public static ChatItemMessage from(ChatItem chatItem) {
        ChatItemMessage message = new ChatItemMessage();
        message.mId = chatItem.getId();
        if (chatItem.getMessage() != null && !chatItem.getMessage().trim().isEmpty()) {
            message.mText = TextUtils.concat(Utils.bold(chatItem.getAuthorName()), ": ", chatItem.getMessage());
        }
        message.mAuthor = ChatItemAuthor.from(chatItem);
        message.mCreatedAt = new Date();

        return message;
    }

    public static ChatItemMessage from(Context context, CommentItem commentItem) {
        String source = commentItem != null ? commentItem.getMessage() : null;
        return fromPart(context, commentItem, source, source, 0, new int[]{
                source != null ? source.length() : 0
        });
    }

    public static List<ChatItemMessage> fromSplit(Context context, CommentItem commentItem) {
        if (!shouldSplit(commentItem)) {
            return Collections.singletonList(from(context, commentItem));
        }

        String source = commentItem.getMessage();
        List<String> parts = TranslationTextSplitter.splitForDisplay(source,
                Math.max(LINE_LENGTH, getRealMaxLen(source)));
        int[] partLengths = new int[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            partLengths[i] = parts.get(i).length();
        }

        List<ChatItemMessage> result = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            result.add(fromPart(context, commentItem,
                    decoratePart(parts.get(i), i, parts.size()), source, i, partLengths));
        }
        return result;
    }

    private static ChatItemMessage fromPart(Context context, CommentItem commentItem,
                                            String displayMessage, String translationSource,
                                            int partIndex, int[] partLengths) {
        ChatItemMessage message = new ChatItemMessage();
        String commentId = stableCommentId(commentItem);
        message.mId = partLengths.length > 1 ? commentId + ":part:" + partIndex : commentId;
        message.mCommentId = commentId;
        message.mTranslationSource = translationSource != null ? translationSource : displayMessage;
        message.mTranslationPartIndex = partIndex;
        message.mTranslationPartLengths = partLengths.clone();

        if (commentItem == null) {
            return message;
        }
        if (displayMessage != null && !displayMessage.trim().isEmpty()) {
            CharSequence header = ServiceHelper.combineItems(
                    " " + Video.TERTIARY_TEXT_DELIM + " ",
                    commentItem.getAuthorName(),
                    commentItem.getLikeCount() != null ? String.format("%s %s", commentItem.getLikeCount(), Helpers.THUMB_UP) : null,
                    commentItem.getPublishedDate(),
                    commentItem.getReplyCount(),
                    commentItem.isLiked() ? String.format("(%s)", context.getString(R.string.you_liked)) : null);
            message.mHeader = Utils.bold(header);
            message.mOriginalMessage = displayMessage;
            message.mShowOriginal = TranslationManager.instance(context).isCommentOriginalVisible();
            message.mText = message.buildText();
        }
        message.mAuthor = ChatItemAuthor.from(commentItem);
        message.mCreatedAt = new Date();
        message.mCommentItem = commentItem;
        return message;
    }

    private static String stableCommentId(CommentItem commentItem) {
        if (commentItem == null) {
            return "comment:unknown";
        }
        String id = commentItem.getId();
        if (id != null && !id.trim().isEmpty()) {
            return id;
        }
        String fallback = String.valueOf(commentItem.getAuthorName()) + "\n"
                + String.valueOf(commentItem.getPublishedDate()) + "\n"
                + String.valueOf(commentItem.getMessage());
        return "comment:" + Integer.toHexString(fallback.hashCode());
    }

    public static String decoratePart(String value, int index, int count) {
        return (index > 0 ? "..." : "") + value + (index < count - 1 ? "..." : "");
    }

    public static boolean shouldSplit(CommentItem commentItem) {
        return commentItem != null && commentItem.getMessage() != null && commentItem.getMessage().length() > getRealMaxLen(commentItem.getMessage());
    }

    private static int getRealMaxLen(String text) {
        if (text == null) {
            return -1;
        }

        String[] split = text.split("\n");

        if (split.length == 1) {
            return MAX_LENGTH;
        }

        List<String> splitNoLongLines = new ArrayList<>();
        for (String line : split) {
            while (line.length() > LINE_LENGTH) {
                int breakPoint = line.lastIndexOf(' ', LINE_LENGTH);

                if (breakPoint == -1) {
                    breakPoint = LINE_LENGTH;
                }

                splitNoLongLines.add(line.substring(0, breakPoint));
                line = line.substring(breakPoint).trim();
            }
            splitNoLongLines.add(line);
        }
        split = splitNoLongLines.toArray(new String[0]);

        int realCount = 0;
        int fakeCount = 0;

        for (String part : split) {
            realCount += part.length();
            fakeCount += Math.max(part.length(), LINE_LENGTH);

            if (fakeCount > MAX_LENGTH) {
                return Math.max(1, realCount);
            }
        }

        return MAX_LENGTH;
    }

    private CharSequence buildText() {
        if (mHeader == null) {
            return mTranslatedMessage != null && !mShowOriginal ? mTranslatedMessage : mOriginalMessage;
        }
        CharSequence body = mOriginalMessage;
        if (mTranslatedMessage != null) {
            body = mShowOriginal
                    ? TextUtils.concat(mOriginalMessage, "\n", Utils.createSmallNewLine(), mTranslatedMessage)
                    : mTranslatedMessage;
        }
        return TextUtils.concat(mHeader, "\n", Utils.createSmallNewLine(), body);
    }

    public String getOriginalMessage() {
        return mOriginalMessage;
    }

    public String getCommentId() {
        return mCommentId;
    }

    public String getTranslationSource() {
        return mTranslationSource;
    }

    public int getTranslationPartIndex() {
        return mTranslationPartIndex;
    }

    public int[] getTranslationPartLengths() {
        return mTranslationPartLengths.clone();
    }

    public void setTranslatedMessage(String translatedMessage, String configuration) {
        mTranslatedMessage = translatedMessage;
        mTranslationConfiguration = translatedMessage != null ? configuration : null;
        mText = buildText();
    }

    public void retainTranslation(String configuration) {
        if (mTranslationConfiguration != null && !mTranslationConfiguration.equals(configuration)) {
            setTranslatedMessage(null, null);
        }
    }

    public void setShowOriginal(boolean showOriginal) {
        if (mShowOriginal == showOriginal) {
            return;
        }
        mShowOriginal = showOriginal;
        mText = buildText();
    }

    public void copyTranslationFrom(ChatItemMessage other) {
        if (other == null) {
            return;
        }
        mTranslatedMessage = other.mTranslatedMessage;
        mTranslationConfiguration = other.mTranslationConfiguration;
        mShowOriginal = other.mShowOriginal;
        mText = buildText();
    }

    /** Splits one full-comment translation back into the original TV part count. */
    public static List<String> splitTranslatedMessage(String translated, int[] sourcePartLengths) {
        return TranslationTextSplitter.splitBySourceLengths(translated, sourcePartLengths);
    }

    @Override
    public String getId() {
        return mId;
    }

    @Override
    public CharSequence getText() {
        return mText;
    }

    @Override
    public ChatItemAuthor getUser() {
        return mAuthor;
    }

    @Override
    public Date getCreatedAt() {
        return mCreatedAt;
    }

    public CommentItem getCommentItem() {
        return mCommentItem;
    }
}
