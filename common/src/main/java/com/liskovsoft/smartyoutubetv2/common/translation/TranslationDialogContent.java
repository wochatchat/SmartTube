package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

/** View-scoped description translation; completing a request never opens a dialog. */
public final class TranslationDialogContent implements CharSequence {
    public enum Action {
        TRANSLATE, LOADING, SHOW_ORIGINAL, SHOW_TRANSLATED
    }

    private final TranslationManager mManager;
    private final String mOriginal;
    private final TranslationManager.SettingsListener mSettingsListener = this::refreshSettings;
    private String mConfiguration;
    private String mTranslated;
    private boolean mShowTranslated;
    private boolean mLoading;
    private long mRequestId;
    private Runnable mOnChanged;

    @NonNull
    public static TranslationDialogContent create(@NonNull android.content.Context context,
                                                   @NonNull String original) {
        return new TranslationDialogContent(TranslationManager.instance(context), original);
    }

    TranslationDialogContent(@NonNull TranslationManager manager, @NonNull String original) {
        mManager = manager;
        mOriginal = original;
        mConfiguration = manager.getConfigurationKey();
    }

    public void attach(@NonNull Runnable onChanged) {
        detach();
        mOnChanged = onChanged;
        mManager.addSettingsListener(mSettingsListener);
        refreshSettings();
    }

    public void detach() {
        mManager.removeSettingsListener(mSettingsListener);
        mOnChanged = null;
        mLoading = false;
        mRequestId++;
    }

    @NonNull
    public String getText() {
        return mShowTranslated && mTranslated != null ? mTranslated : mOriginal;
    }

    public boolean canTranslate() {
        return mManager.isEnabled() && !mOriginal.trim().isEmpty();
    }

    @NonNull
    public Action getAction() {
        if (mLoading) {
            return Action.LOADING;
        }
        if (mTranslated == null) {
            return Action.TRANSLATE;
        }
        return mShowTranslated ? Action.SHOW_ORIGINAL : Action.SHOW_TRANSLATED;
    }

    public void performAction() {
        if (mOnChanged == null || !canTranslate() || mLoading) {
            return;
        }
        if (mTranslated != null) {
            mShowTranslated = !mShowTranslated;
            notifyChanged();
            return;
        }
        mLoading = true;
        final long requestId = ++mRequestId;
        final String configuration = mManager.getConfigurationKey();
        notifyChanged();
        mManager.translateText(mOriginal, (source, translated, fromCache) -> {
            if (mOnChanged == null || requestId != mRequestId
                    || !configuration.equals(mManager.getConfigurationKey())
                    || !mOriginal.equals(source)) {
                return;
            }
            mLoading = false;
            if (!translated.trim().isEmpty() && !mOriginal.equals(translated)) {
                mTranslated = translated;
                mShowTranslated = true;
            }
            notifyChanged();
        });
    }

    private void refreshSettings() {
        String configuration = mManager.getConfigurationKey();
        if (!configuration.equals(mConfiguration)) {
            mConfiguration = configuration;
            mTranslated = null;
            mShowTranslated = false;
            mLoading = false;
            mRequestId++;
        }
        notifyChanged();
    }

    private void notifyChanged() {
        if (mOnChanged != null) {
            mOnChanged.run();
        }
    }

    // The option/Preference transports the immutable original. Views use getText().
    @Override
    public int length() {
        return mOriginal.length();
    }

    @Override
    public char charAt(int index) {
        return mOriginal.charAt(index);
    }

    @Override
    @NonNull
    public CharSequence subSequence(int start, int end) {
        return mOriginal.subSequence(start, end);
    }

    @Override
    @NonNull
    public String toString() {
        return mOriginal;
    }
}
