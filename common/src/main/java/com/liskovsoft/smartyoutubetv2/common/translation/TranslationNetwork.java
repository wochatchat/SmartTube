package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Shared bounded retry policy for translation providers. */
final class TranslationNetwork {
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 300L;

    static final class HttpException extends IOException {
        final long retryAfterMs;

        HttpException(int status, long retryAfterMs) {
            super("translation HTTP " + status);
            this.retryAfterMs = retryAfterMs;
        }
    }

    private TranslationNetwork() {
    }

    @NonNull
    static Response execute(@NonNull OkHttpClient client, @NonNull Request request) throws IOException {
        IOException lastError = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                okhttp3.Call call = client.newCall(request);
                call.timeout().timeout(25L, TimeUnit.SECONDS);
                Response response = call.execute();
                long retryAfterMs = TranslationRetryAfter.delayMillis(response, System.currentTimeMillis());
                if (!response.isSuccessful() && (response.code() == 429 || retryAfterMs > 0L)) {
                    int status = response.code();
                    response.close();
                    throw new HttpException(status, retryAfterMs);
                }
                if (!isRetryable(response.code()) || attempt == MAX_ATTEMPTS - 1) {
                    return response;
                }
                response.close();
            } catch (HttpException error) {
                // The provider's cooldown handles this; do not retry a rate limit in this call.
                throw error;
            } catch (IOException error) {
                lastError = error;
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw error;
                }
            }
            try {
                Thread.sleep(RETRY_DELAY_MS * (attempt + 1));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("translation retry interrupted", interrupted);
            }
        }
        throw lastError != null ? lastError : new IOException("translation request failed");
    }

    private static boolean isRetryable(int code) {
        return code >= 500 && code <= 599;
    }
}
