package com.liskovsoft.smartyoutubetv2.common.translation;

import android.content.Context;

import androidx.annotation.NonNull;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;

/** Builds a long text dialog with an optional asynchronous translation action. */
public final class TranslationDialogHelper {
    private TranslationDialogHelper() {
    }

    public static void show(@NonNull Context context, @NonNull AppDialogPresenter presenter,
                            CharSequence title, @NonNull String original) {
        TranslationDialogContent content = TranslationDialogContent.create(context, original);
        presenter.clearCategories();
        presenter.appendLongTextCategory(title, UiOptionItem.from(content));
        presenter.showDialog(title);
    }
}
