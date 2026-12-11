package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.Response;

/** Parses both standard Retry-After delay-seconds and HTTP-date values. */
final class TranslationRetryAfter {
    private TranslationRetryAfter() {
    }

    static long delayMillis(@NonNull Response response, long nowMs) {
        String value = response.header("Retry-After");
        if (value == null) {
            return 0L;
        }
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds <= 0L ? 0L : TimeUnit.SECONDS.toMillis(seconds);
        } catch (NumberFormatException ignored) {
            // HTTP servers may send the absolute HTTP-date form instead.
        }
        try {
            java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(
                    "EEE, dd MMM yyyy HH:mm:ss z", Locale.US);
            format.setLenient(false);
            Date retryAt = format.parse(value.trim());
            return retryAt == null ? 0L : Math.max(0L, retryAt.getTime() - nowMs);
        } catch (java.text.ParseException ignored) {
            return 0L;
        }
    }
}
