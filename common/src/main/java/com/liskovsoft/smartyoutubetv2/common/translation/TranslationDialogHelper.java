package com.liskovsoft.smartyoutubetv2.common.translation;

import android.content.Context;

import androidx.annotation.NonNull;

import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;

/** Builds a long text dialog with an optional asynchronous translation action. */
public final class TranslationDialogHelper {
    private TranslationDialogHelper() {
    }

    public static void show(@NonNull Context context, @NonNull AppDialogPresenter presenter,
                            CharSequence title, @NonNull String original) {
        showContent(context, presenter, title, original, null);
    }

    private static void showContent(@NonNull Context context, @NonNull AppDialogPresenter presenter,
                                    CharSequence title, @NonNull String original,
                                    String translated) {
        presenter.clearCategories();
        String content = translated != null ? translated : original;
        presenter.appendLongTextCategory(title, UiOptionItem.from(content));

        TranslationManager manager = TranslationManager.instance(context);
        if (translated != null) {
            presenter.appendSingleButton(UiOptionItem.from(
                    context.getString(R.string.translation_show_original),
                    option -> showContent(context, presenter, title, original, null)));
        } else if (manager.isEnabled()) {
            presenter.appendSingleButton(UiOptionItem.from(
                    context.getString(R.string.translation_translate),
                    option -> manager.translateText(original, (source, result, fromCache) -> {
                        if (!source.equals(result)) {
                            showContent(context, presenter, title, original, result);
                        }
                    })));
        }

        presenter.showDialog(title);
    }
}
