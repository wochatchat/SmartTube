package com.liskovsoft.smartyoutubetv2.tv.ui.dialogs.other;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import com.liskovsoft.smartyoutubetv2.common.translation.TranslationDialogContent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView.Adapter;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.preference.LeanbackListPreferenceDialogFragment;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;

import java.util.Set;

public class StringListPreferenceDialogFragment extends LeanbackListPreferenceDialogFragment {
    private static final String SAVE_TRANSLATION = "description_translation";
    private boolean mIsTransparent;
    private boolean mRestoreTranslation;
    private TranslationDialogContent mTranslationContent;

    public static StringListPreferenceDialogFragment newInstanceStringList(String key) {
        final Bundle args = new Bundle(1);
        args.putString(ARG_KEY, key);

        final StringListPreferenceDialogFragment
                fragment = new StringListPreferenceDialogFragment();
        fragment.setArguments(args);

        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mRestoreTranslation = savedInstanceState != null
                && savedInstanceState.getBoolean(SAVE_TRANSLATION);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(SAVE_TRANSLATION, mTranslationContent != null || mRestoreTranslation
                || getDialogMessage() instanceof TranslationDialogContent);
    }

    @Override
    public Adapter<ViewHolder> onCreateAdapter() {
        return new AdapterMultiStrings(mEntries, mEntryValues, mInitialSelections);
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = super.onCreateView(inflater, container, savedInstanceState);

        if (view != null) {
            TextView message = (TextView) view.findViewById(android.R.id.message);
            if (message != null && message.getVisibility() == View.VISIBLE) {
                if (getDialogMessage() instanceof TranslationDialogContent) {
                    mTranslationContent = (TranslationDialogContent) getDialogMessage();
                } else if (mRestoreTranslation) {
                    mTranslationContent = TranslationDialogContent.create(
                            view.getContext(), getDialogMessage().toString());
                }
                if (mTranslationContent != null) {
                    mTranslationContent.attach(() -> updateTranslationContent(view, message));
                }
            }
        }

        if (mIsTransparent && view != null) {
            ViewUtil.enableTransparentDialog(getActivity(), view);
        }

        return view;
    }

    private void updateTranslationContent(View view, TextView message) {
        TranslationDialogContent content = mTranslationContent;
        if (content == null) {
            return;
        }
        Button action = (Button) view.findViewById(R.id.translation_action);
        if (action == null) {
            ViewGroup parent = (ViewGroup) message.getParent();
            int index = parent.indexOfChild(message);
            parent.removeView(message);
            ScrollView scroll = new ScrollView(view.getContext());
            scroll.setFillViewport(true);
            scroll.addView(message, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            parent.addView(scroll, index, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            action = new Button(view.getContext());
            action.setId(R.id.translation_action);
            action.setOnClickListener(v -> content.performAction());
            parent.addView(action, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (!TextUtils.equals(message.getText(), content.getText())) {
            bindDialogMessage(message, content.getText());
        }
        action.setVisibility(content.canTranslate() ? View.VISIBLE : View.GONE);
        switch (content.getAction()) {
            case LOADING:
                action.setText(R.string.translation_loading);
                break;
            case SHOW_ORIGINAL:
                action.setText(R.string.translation_show_original);
                break;
            case SHOW_TRANSLATED:
                action.setText(R.string.translation_show_translated);
                break;
            default:
                action.setText(R.string.translation_translate);
        }
    }

    @Override
    public void onDestroyView() {
        if (mTranslationContent != null) {
            mTranslationContent.detach();
            mTranslationContent = null;
        }
        super.onDestroyView();
    }

    public void enableTransparent(boolean enable) {
        mIsTransparent = enable;
    }

    public class AdapterMultiStrings extends AdapterMulti {
        public AdapterMultiStrings(CharSequence[] entries, CharSequence[] entryValues, Set<String> initialSelections) {
            super(entries, entryValues, initialSelections);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            final View view = inflater.inflate(R.layout.dialog_list_preference_item_multi, parent,
                    false);
            return new ViewHolder(view, this);
        }

        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            holder.getWidgetView().setChecked(
                    mSelections.contains(mEntryValues[position].toString()));
            holder.getTitleView().setText(mEntries[position]);
        }
    }
}
