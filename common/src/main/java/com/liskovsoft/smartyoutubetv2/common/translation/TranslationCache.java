package com.liskovsoft.smartyoutubetv2.common.translation;

import android.content.Context;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small memory and disk LRU for translated strings. */
final class TranslationCache {
    private static final int MAX_ENTRIES = 400;
    private static final String DIRECTORY = "translation-cache";
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private final LruCache<String, String> mMemory = new LruCache<>(MAX_ENTRIES);
    private final File mDirectory;
    private final ExecutorService mWriter = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "smarttube-translation-cache");
        thread.setDaemon(true);
        return thread;
    });

    TranslationCache(@NonNull Context context) {
        mDirectory = new File(context.getFilesDir(), DIRECTORY);
        //noinspection ResultOfMethodCallIgnored
        mDirectory.mkdirs();
    }

    @Nullable
    synchronized String getMemory(@NonNull String provider, @NonNull String target, @NonNull String source) {
        return mMemory.get(key(provider, target, source));
    }

    @Nullable
    synchronized String get(@NonNull String provider, @NonNull String target, @NonNull String source) {
        String cacheKey = key(provider, target, source);
        String value = mMemory.get(cacheKey);
        if (value != null) {
            return value;
        }
        File file = new File(mDirectory, cacheKey);
        if (!file.isFile()) {
            return null;
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            InputStream input = new FileInputStream(file);
            try {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            } finally {
                input.close();
            }
            value = new String(output.toByteArray(), UTF_8);
            if (value.trim().isEmpty()) {
                file.delete();
                return null;
            }
            mMemory.put(cacheKey, value);
            //noinspection ResultOfMethodCallIgnored
            file.setLastModified(System.currentTimeMillis());
            return value;
        } catch (IOException | RuntimeException ignored) {
            // A damaged cache item is disposable. The caller retries the provider.
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return null;
        }
    }

    void put(@NonNull String provider, @NonNull String target, @NonNull String source,
             @NonNull String value) {
        final String cacheKey = key(provider, target, source);
        synchronized (this) {
            mMemory.put(cacheKey, value);
        }
        mWriter.execute(() -> {
            File temp = new File(mDirectory, cacheKey + ".tmp");
            File targetFile = new File(mDirectory, cacheKey);
            try {
                OutputStream output = new FileOutputStream(temp);
                try {
                    output.write(value.getBytes(UTF_8));
                } finally {
                    output.close();
                }
                if (!temp.renameTo(targetFile)) {
                    temp.delete();
                }
                trimFiles();
            } catch (IOException | RuntimeException ignored) {
                temp.delete();
            }
        });
    }

    void clear() {
        synchronized (this) {
            mMemory.evictAll();
        }
        mWriter.execute(() -> {
            File[] files = mDirectory.listFiles();
            if (files != null) {
                for (File file : files) {
                    file.delete();
                }
            }
        });
    }

    private void trimFiles() {
        File[] files = mDirectory.listFiles();
        if (files == null || files.length <= MAX_ENTRIES) {
            return;
        }
        List<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, files);
        Collections.sort(sorted, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < sorted.size() - MAX_ENTRIES; i++) {
            sorted.get(i).delete();
        }
    }

    @NonNull
    static String key(@NonNull String provider, @NonNull String target, @NonNull String source) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((provider + "\n" + target + "\n" + source).getBytes(UTF_8));
            StringBuilder result = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) {
                result.append(String.format(Locale.US, "%02x", value & 0xff));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
