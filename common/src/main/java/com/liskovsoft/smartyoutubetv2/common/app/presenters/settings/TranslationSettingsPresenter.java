package com.liskovsoft.smartyoutubetv2.common.app.presenters.settings;

import android.content.Context;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.translation.TranslationManager;

import java.util.ArrayList;
import java.util.List;

/** TV settings for the optional title, description and comment translation layer. */
public class TranslationSettingsPresenter extends BasePresenter<Void> {
    private final TranslationManager mTranslationManager;

    private TranslationSettingsPresenter(Context context) {
        super(context);
        mTranslationManager = TranslationManager.instance(context);
    }

    public static TranslationSettingsPresenter instance(Context context) {
        return new TranslationSettingsPresenter(context);
    }

    public void show() {
        AppDialogPresenter settingsPresenter = AppDialogPresenter.instance(getContext());

        settingsPresenter.appendSingleSwitch(UiOptionItem.from(
                getContext().getString(R.string.translation_enabled),
                option -> mTranslationManager.setEnabled(option.isSelected()),
                mTranslationManager.isEnabled()));
        settingsPresenter.appendRadioCategory(
                getContext().getString(R.string.translation_target_language), targetLanguages());
        settingsPresenter.appendRadioCategory(
                getContext().getString(R.string.translation_provider), providers());
        settingsPresenter.appendSingleSwitch(UiOptionItem.from(
                getContext().getString(R.string.translation_original_and_translated),
                option -> mTranslationManager.setCommentOriginalVisible(option.isSelected()),
                mTranslationManager.isCommentOriginalVisible()));
        settingsPresenter.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.translation_health, healthTitle()),
                option -> mTranslationManager.clearHealthStatus()));
        settingsPresenter.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.translation_statistics),
                option -> showStatistics()));
        settingsPresenter.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.translation_clear_statistics),
                option -> {
                    mTranslationManager.clearStatistics();
                    MessageHelpers.showMessage(getContext(), R.string.translation_statistics_cleared);
                }));
        settingsPresenter.appendSingleButton(UiOptionItem.from(
                getContext().getString(R.string.translation_clear_cache),
                option -> {
                    mTranslationManager.clearCache();
                    MessageHelpers.showMessage(getContext(), R.string.translation_cache_cleared);
                }));

        settingsPresenter.showDialog(getContext().getString(R.string.settings_translation));
    }

    private List<OptionItem> targetLanguages() {
        String selected = mTranslationManager.getTargetLanguageSetting();
        List<OptionItem> options = new ArrayList<>();
        addTarget(options, R.string.translation_language_default, "", selected);
        addTarget(options, R.string.translation_language_zh_cn, "zh-CN", selected);
        addTarget(options, R.string.translation_language_zh_tw, "zh-TW", selected);
        addTarget(options, R.string.translation_language_en, "en", selected);
        return options;
    }

    private void addTarget(List<OptionItem> options, int titleRes, String value, String selected) {
        options.add(UiOptionItem.from(
                getContext().getString(titleRes),
                option -> mTranslationManager.setTargetLanguage((String) option.getData()),
                value.equals(selected), value));
    }

    private List<OptionItem> providers() {
        List<OptionItem> options = new ArrayList<>();
        options.add(UiOptionItem.from(
                getContext().getString(R.string.translation_provider_google),
                option -> mTranslationManager.setEngine(TranslationManager.ENGINE_GOOGLE),
                mTranslationManager.getEngine() == TranslationManager.ENGINE_GOOGLE));
        options.add(UiOptionItem.from(
                getContext().getString(R.string.translation_provider_microsoft),
                option -> mTranslationManager.setEngine(TranslationManager.ENGINE_MICROSOFT),
                mTranslationManager.getEngine() == TranslationManager.ENGINE_MICROSOFT));
        options.add(UiOptionItem.from(
                getContext().getString(R.string.translation_provider_volcengine),
                option -> mTranslationManager.setEngine(TranslationManager.ENGINE_VOLCENGINE),
                mTranslationManager.getEngine() == TranslationManager.ENGINE_VOLCENGINE));
        options.add(UiOptionItem.from(
                getContext().getString(R.string.translation_provider_google2),
                option -> mTranslationManager.setEngine(TranslationManager.ENGINE_GOOGLE2),
                mTranslationManager.getEngine() == TranslationManager.ENGINE_GOOGLE2));
        return options;
    }

    private void showStatistics() {
        TranslationManager.Statistics statistics = mTranslationManager.statistics();
        String value = getContext().getString(R.string.translation_statistics_summary,
                mTranslationManager.getEngineId(), statistics.requests,
                statistics.requests == 0L ? 0L : statistics.successes * 100L / statistics.requests,
                statistics.averageResponseMs, statistics.cacheHitPercent, statistics.fallbacks,
                (statistics.cooldownMs + 999L) / 1000L);
        MessageHelpers.showLongMessage(getContext(), value);
    }

    private String healthTitle() {
        String status = mTranslationManager.healthStatus();
        if ("ok".equals(status)) {
            return getContext().getString(R.string.translation_health_ok);
        }
        if ("error".equals(status)) {
            return getContext().getString(R.string.translation_health_error);
        }
        return getContext().getString(R.string.translation_health_unknown);
    }
}
