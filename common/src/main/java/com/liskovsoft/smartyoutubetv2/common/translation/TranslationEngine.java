package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.List;

/** A text translation provider. Implementations perform blocking work off the main thread. */
public interface TranslationEngine {
    /** Translates values in order and returns one value for every input value. */
    @NonNull
    List<String> translate(@NonNull List<String> texts, @NonNull String targetLanguage) throws IOException;

    @Nullable
    String detectLanguage(@NonNull String text) throws IOException;

    @NonNull
    String id();
}
