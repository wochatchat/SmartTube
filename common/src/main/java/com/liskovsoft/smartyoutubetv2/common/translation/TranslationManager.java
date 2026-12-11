package com.liskovsoft.smartyoutubetv2.common.translation;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.OkHttpClient;

/** Application translation service. Callbacks are always delivered on the main thread. */
public final class TranslationManager {
    public interface Callback {
        void onResult(@NonNull String original, @NonNull String translated, boolean fromCache);
    }

    public interface BatchCallback {
        void onResult(@NonNull List<String> originals, @NonNull List<String> translated);
    }

    public interface SettingsListener {
        void onTranslationSettingsChanged();
    }

    /** In-memory aggregates since app startup or the last reset. Contains no source text. */
    public static final class Statistics {
        public final long requests;
        public final long successes;
        public final long averageResponseMs;
        public final int cacheHitPercent;
        public final long fallbacks;
        public final long cooldownMs;

        Statistics(long requests, long successes, long averageResponseMs,
                   int cacheHitPercent, long fallbacks, long cooldownMs) {
            this.requests = requests;
            this.successes = successes;
            this.averageResponseMs = averageResponseMs;
            this.cacheHitPercent = cacheHitPercent;
            this.fallbacks = fallbacks;
            this.cooldownMs = cooldownMs;
        }
    }

    private static final String PREFS = "smarttube_translation";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_TARGET = "target_language";
    private static final String KEY_ENGINE = "engine";
    private static final String KEY_COMMENT_ORIGINAL = "comment_original";
    private static final int MAX_BATCH_TEXTS = 20;
    private static final int MAX_BATCH_CHARS = 12000;
    private static final int MAX_TEXT_CHARS = 4500;

    public static final int ENGINE_GOOGLE = 0;
    public static final int ENGINE_MICROSOFT = 1;
    public static final int ENGINE_VOLCENGINE = 2;
    public static final int ENGINE_GOOGLE2 = 3;
    public static final int PRIORITY_BACKGROUND = 10;
    public static final int PRIORITY_PREFETCH = 30;
    public static final int PRIORITY_VISIBLE = 60;
    public static final int PRIORITY_INTERACTIVE = 100;

    private static volatile TranslationManager sInstance;

    private final SharedPreferences mPrefs;
    private final TranslationEngine mGoogle;
    private final TranslationEngine mMicrosoft;
    private final TranslationEngine mVolcengine;
    private final TranslationEngine mGoogle2;
    private final TranslationCache mCache;
    private static final class TranslationTask implements Runnable, Comparable<TranslationTask> {
        private final int priority;
        private final long sequence;
        private final Runnable work;

        TranslationTask(int priority, long sequence, Runnable work) {
            this.priority = priority;
            this.sequence = sequence;
            this.work = work;
        }

        @Override
        public void run() {
            work.run();
        }

        @Override
        public int compareTo(@NonNull TranslationTask other) {
            int byPriority = Integer.compare(other.priority, priority);
            return byPriority != 0 ? byPriority : Long.compare(sequence, other.sequence);
        }
    }

    private final ThreadPoolExecutor mWorker = new ThreadPoolExecutor(
            3, 3, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "smarttube-translation");
                thread.setDaemon(true);
                return thread;
            });
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final AtomicLong mSequence = new AtomicLong();
    private final AtomicLong mConfigurationRevision = new AtomicLong();
    private final Map<String, List<Callback>> mPending = new HashMap<>();
    private final Map<String, TranslationProviderState> mProviderStates = new HashMap<>();
    private final List<WeakReference<SettingsListener>> mSettingsListeners = new ArrayList<>();

    private TranslationManager(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        mPrefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        mGoogle = new GoogleFreeEngine(client);
        mMicrosoft = new MicrosoftTranslateEngine(client);
        mVolcengine = new VolcengineTranslateEngine(client);
        mGoogle2 = new Google2TranslateEngine(client);
        mCache = new TranslationCache(appContext);
    }

    @NonNull
    public static TranslationManager instance(@NonNull Context context) {
        TranslationManager result = sInstance;
        if (result == null) {
            synchronized (TranslationManager.class) {
                result = sInstance;
                if (result == null) {
                    result = new TranslationManager(context);
                    sInstance = result;
                }
            }
        }
        return result;
    }

    public boolean isEnabled() {
        return mPrefs.getBoolean(KEY_ENABLED, false);
    }

    /** Identifies the provider, target language, and enabled state for UI callback validation. */
    @NonNull
    public String getConfigurationKey() {
        return (isEnabled() ? "enabled" : "disabled") + "\n"
                + engine().id() + "\n" + getTargetLanguage() + "\n"
                + mConfigurationRevision.get();
    }

    public void setEnabled(boolean enabled) {
        if (isEnabled() == enabled) {
            return;
        }
        mPrefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        notifySettingsChanged();
    }

    public boolean isCommentOriginalVisible() {
        return mPrefs.getBoolean(KEY_COMMENT_ORIGINAL, false);
    }

    public void setCommentOriginalVisible(boolean visible) {
        if (isCommentOriginalVisible() == visible) {
            return;
        }
        mPrefs.edit().putBoolean(KEY_COMMENT_ORIGINAL, visible).apply();
        notifySettingsChanged(false);
    }

    @NonNull
    public String getTargetLanguageSetting() {
        return mPrefs.getString(KEY_TARGET, "");
    }

    @NonNull
    public String getTargetLanguage() {
        String configured = getTargetLanguageSetting();
        return configured.trim().isEmpty() ? systemLanguage() : configured;
    }

    public void setTargetLanguage(@NonNull String language) {
        String normalized = normalizeLanguage(language);
        if (normalized.equals(getTargetLanguageSetting())) {
            return;
        }
        mPrefs.edit().putString(KEY_TARGET, normalized).apply();
        notifySettingsChanged();
    }

    public int getEngine() {
        int value = mPrefs.getInt(KEY_ENGINE, ENGINE_GOOGLE);
        if (value == ENGINE_MICROSOFT || value == ENGINE_VOLCENGINE || value == ENGINE_GOOGLE2) {
            return value;
        }
        return ENGINE_GOOGLE;
    }

    public void setEngine(int engine) {
        int normalized = engine == ENGINE_MICROSOFT || engine == ENGINE_VOLCENGINE
                || engine == ENGINE_GOOGLE2 ? engine : ENGINE_GOOGLE;
        if (getEngine() == normalized) {
            return;
        }
        mPrefs.edit().putInt(KEY_ENGINE, normalized).apply();
        notifySettingsChanged();
    }

    public void addSettingsListener(@NonNull SettingsListener listener) {
        synchronized (mSettingsListeners) {
            for (WeakReference<SettingsListener> reference : mSettingsListeners) {
                if (reference.get() == listener) {
                    return;
                }
            }
            mSettingsListeners.add(new WeakReference<>(listener));
        }
    }

    public void removeSettingsListener(@NonNull SettingsListener listener) {
        synchronized (mSettingsListeners) {
            Iterator<WeakReference<SettingsListener>> iterator = mSettingsListeners.iterator();
            while (iterator.hasNext()) {
                SettingsListener current = iterator.next().get();
                if (current == null || current == listener) {
                    iterator.remove();
                }
            }
        }
    }

    private void notifySettingsChanged() {
        notifySettingsChanged(true);
    }

    private void notifySettingsChanged(boolean invalidateTranslations) {
        if (invalidateTranslations) {
            mConfigurationRevision.incrementAndGet();
        }
        List<SettingsListener> listeners = new ArrayList<>();
        synchronized (mSettingsListeners) {
            Iterator<WeakReference<SettingsListener>> iterator = mSettingsListeners.iterator();
            while (iterator.hasNext()) {
                SettingsListener listener = iterator.next().get();
                if (listener == null) {
                    iterator.remove();
                } else {
                    listeners.add(listener);
                }
            }
        }
        if (!listeners.isEmpty()) {
            mMain.post(() -> {
                for (SettingsListener listener : listeners) {
                    listener.onTranslationSettingsChanged();
                }
            });
        }
    }

    @NonNull
    public String getEngineId() {
        return engine().id();
    }

    @NonNull
    public String healthStatus() {
        return mPrefs.getString("health_" + engine().id(), "unknown");
    }

    public void clearHealthStatus() {
        mPrefs.edit().remove("health_" + engine().id()).apply();
    }

    @NonNull
    public Statistics statistics() {
        return providerState(engine()).snapshot(android.os.SystemClock.elapsedRealtime());
    }

    public void clearStatistics() {
        providerState(engine()).clearStatistics();
    }

    @NonNull
    private TranslationProviderState providerState(@NonNull TranslationEngine engine) {
        synchronized (mProviderStates) {
            TranslationProviderState state = mProviderStates.get(engine.id());
            if (state == null) {
                state = new TranslationProviderState();
                mProviderStates.put(engine.id(), state);
            }
            return state;
        }
    }

    public void clearCache() {
        mCache.clear();
    }

    /** Translates a long text asynchronously and falls back to the original value. */
    public void translateText(@NonNull String original, @NonNull Callback callback) {
        translate(original, PRIORITY_INTERACTIVE, callback);
    }

    @Nullable
    public String cachedTranslation(@NonNull String original) {
        if (!isEnabled() || original.trim().isEmpty()) {
            return null;
        }
        TranslationEngine engine = engine();
        String value = mCache.getMemory(engine.id(), getTargetLanguage(), original);
        if (value != null) {
            providerState(engine).recordText(true);
        }
        return value;
    }

    public void translate(@NonNull String original, @NonNull Callback callback) {
        translate(original, PRIORITY_INTERACTIVE, callback);
    }

    public void translate(@NonNull String original, int priority, @NonNull Callback callback) {
        final String configuration = getConfigurationKey();
        if (!isEnabled() || original.trim().isEmpty()) {
            mMain.post(() -> callback.onResult(original, original, true));
            return;
        }
        final TranslationEngine engine = engine();
        final String target = getTargetLanguage();
        final String key = configuration + "\n" + original;
        String cached = mCache.getMemory(engine.id(), target, original);
        if (cached != null) {
            providerState(engine).recordText(true);
            final String cachedValue = cached;
            mMain.post(() -> {
                boolean currentConfiguration = configuration.equals(getConfigurationKey());
                callback.onResult(original, currentConfiguration ? cachedValue : original, currentConfiguration);
            });
            return;
        }
        synchronized (mPending) {
            List<Callback> callbacks = mPending.get(key);
            if (callbacks != null) {
                callbacks.add(callback);
                return;
            }
            callbacks = new ArrayList<>();
            callbacks.add(callback);
            mPending.put(key, callbacks);
        }
        submit(priority, () -> {
            TranslationProviderState state = providerState(engine);
            String result = mCache.get(engine.id(), target, original);
            boolean fromCache = result != null;
            state.recordText(fromCache);
            if (!fromCache) {
                List<String> values = requestTranslation(engine, Collections.singletonList(original), target);
                result = values == null || values.isEmpty() ? original : values.get(0);
                if (values != null && !values.isEmpty()) {
                    mCache.put(engine.id(), target, original, result);
                }
            }
            final String translated = result;
            final boolean cachedResult = fromCache;
            mMain.post(() -> {
                List<Callback> callbacks;
                synchronized (mPending) {
                    callbacks = mPending.remove(key);
                }
                if (callbacks == null) {
                    return;
                }
                boolean currentConfiguration = configuration.equals(getConfigurationKey());
                String value = currentConfiguration ? translated : original;
                boolean resultFromCache = currentConfiguration && cachedResult;
                for (Callback item : callbacks) {
                    item.onResult(original, value, resultFromCache);
                }
            });
        });
    }

    public void translate(@NonNull List<String> originals, @NonNull BatchCallback callback) {
        translate(originals, PRIORITY_BACKGROUND, callback);
    }

    public void translate(@NonNull List<String> originals, int priority, @NonNull BatchCallback callback) {
        final List<String> input = new ArrayList<>(originals);
        final String configuration = getConfigurationKey();
        if (!isEnabled() || input.isEmpty()) {
            mMain.post(() -> callback.onResult(input, input));
            return;
        }
        final TranslationEngine engine = engine();
        final String target = getTargetLanguage();
        submit(priority, () -> {
            List<String> result = new ArrayList<>(Collections.nCopies(input.size(), (String) null));
            List<String> misses = new ArrayList<>();
            List<Integer> positions = new ArrayList<>();
            TranslationProviderState state = providerState(engine);
            long cacheHits = 0L;
            for (int i = 0; i < input.size(); i++) {
                String value = input.get(i);
                String cached = mCache.get(engine.id(), target, value);
                if (cached == null) {
                    misses.add(value);
                    positions.add(i);
                } else {
                    cacheHits++;
                    result.set(i, cached);
                }
            }
            state.recordText(true, cacheHits);
            state.recordText(false, misses.size());
            int start = 0;
            while (start < misses.size()) {
                int end = chunkEnd(misses, start);
                List<String> chunk = misses.subList(start, end);
                List<String> translated = requestTranslation(engine, chunk, target);
                for (int i = 0; i < chunk.size(); i++) {
                    String value = translated != null ? translated.get(i) : chunk.get(i);
                    if (translated != null) {
                        mCache.put(engine.id(), target, chunk.get(i), value);
                    }
                    result.set(positions.get(start + i), value);
                }
                start = end;
            }
            for (int i = 0; i < result.size(); i++) {
                if (result.get(i) == null) {
                    result.set(i, input.get(i));
                }
            }
            final List<String> completed = result;
            mMain.post(() -> callback.onResult(
                    input,
                    configuration.equals(getConfigurationKey()) ? completed : input));
        });
    }

    private void submit(int priority, @NonNull Runnable work) {
        mWorker.execute(new TranslationTask(priority, mSequence.getAndIncrement(), work));
    }

    @NonNull
    private TranslationEngine engine() {
        switch (getEngine()) {
            case ENGINE_MICROSOFT:
                return mMicrosoft;
            case ENGINE_VOLCENGINE:
                return mVolcengine;
            case ENGINE_GOOGLE2:
                return mGoogle2;
            default:
                return mGoogle;
        }
    }

    private void recordHealth(@NonNull TranslationEngine engine, boolean success) {
        mPrefs.edit().putString("health_" + engine.id(), success ? "ok" : "error").apply();
    }

    @Nullable
    private List<String> requestTranslation(@NonNull TranslationEngine engine,
                                            @NonNull List<String> values,
                                            @NonNull String target) {
        TranslationProviderState state = providerState(engine);
        long startedAt = android.os.SystemClock.elapsedRealtime();
        long generation = state.tryAcquire(startedAt);
        if (generation < 0L) {
            state.recordFallbacks(values.size());
            return null;
        }
        boolean success = false;
        long retryAfter = 0L;
        try {
            List<String> translated = translateChunk(engine, values, target);
            success = true;
            return translated;
        } catch (TranslationNetwork.HttpException error) {
            retryAfter = error.retryAfterMs;
        } catch (IOException | RuntimeException ignored) {
            // Only aggregate outcomes are retained; provider errors cannot replace UI text.
        } finally {
            long finishedAt = android.os.SystemClock.elapsedRealtime();
            state.recordResult(generation, success, finishedAt - startedAt, retryAfter, finishedAt);
            recordHealth(engine, success && state.retryAfterMs(finishedAt) == 0L);
            if (!success) {
                state.recordFallbacks(values.size());
            }
        }
        return null;
    }

    @NonNull
    private static List<String> translateChunk(@NonNull TranslationEngine engine,
                                                @NonNull List<String> values,
                                                @NonNull String target) throws IOException {
        List<String> expanded = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (String value : values) {
            List<String> parts = splitText(value);
            expanded.addAll(parts);
            counts.add(parts.size());
        }
        List<String> translated = new ArrayList<>(expanded.size());
        int requestStart = 0;
        while (requestStart < expanded.size()) {
            int requestEnd = chunkEnd(expanded, requestStart);
            List<String> request = expanded.subList(requestStart, requestEnd);
            List<String> response = engine.translate(request, target);
            if (response.size() != request.size()) {
                throw new IOException("translation response size mismatch");
            }
            for (String value : response) {
                if (value == null || value.trim().isEmpty()) {
                    throw new IOException("translation response contains empty text");
                }
            }
            translated.addAll(response);
            requestStart = requestEnd;
        }
        List<String> result = new ArrayList<>(values.size());
        int offset = 0;
        for (int count : counts) {
            StringBuilder merged = new StringBuilder();
            for (int i = 0; i < count; i++) {
                merged.append(translated.get(offset++));
            }
            result.add(merged.toString());
        }
        return result;
    }

    @NonNull
    static List<String> splitText(@NonNull String value) {
        if (value.length() <= MAX_TEXT_CHARS) {
            return Collections.singletonList(value);
        }
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < value.length()) {
            int end = Math.min(value.length(), start + MAX_TEXT_CHARS);
            if (end < value.length()) {
                int split = value.lastIndexOf('\n', end - 1);
                if (split <= start + MAX_TEXT_CHARS / 2) {
                    split = value.lastIndexOf(' ', end - 1);
                }
                if (split > start + MAX_TEXT_CHARS / 2) {
                    end = split + 1;
                }
            }
            if (end < value.length() && end > start
                    && (Character.isHighSurrogate(value.charAt(end - 1))
                    && Character.isLowSurrogate(value.charAt(end))
                    || value.charAt(end - 1) == '\r' && value.charAt(end) == '\n')) {
                end--;
            }
            result.add(value.substring(start, end));
            start = end;
        }
        return result;
    }

    private static int chunkEnd(List<String> values, int start) {
        int end = start;
        int chars = 0;
        int texts = 0;
        while (end < values.size()) {
            String value = values.get(end);
            int length = value != null ? value.length() : 0;
            int parts = Math.max(1, (length + MAX_TEXT_CHARS - 1) / MAX_TEXT_CHARS);
            if (end > start && (texts + parts > MAX_BATCH_TEXTS || chars + length > MAX_BATCH_CHARS)) {
                break;
            }
            chars += length;
            texts += parts;
            end++;
        }
        return Math.max(start + 1, end);
    }

    @NonNull
    private static String systemLanguage() {
        Locale locale = Locale.getDefault();
        String language = locale.getLanguage();
        String country = locale.getCountry();
        return country.isEmpty() ? language : language + "-" + country;
    }

    @NonNull
    static String normalizeLanguage(@NonNull String language) {
        return language.replace('_', '-').trim();
    }
}
