package com.liskovsoft.smartyoutubetv2.common.translation;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class TranslationNetworkTest {
    private static final Request REQUEST = new Request.Builder().url("https://example.com/translate").build();

    @Test
    public void rateLimitDoesNotImmediatelyRetry() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            attempts.incrementAndGet();
            return response(429, "60");
        }).build();
        try {
            TranslationNetwork.execute(client, REQUEST);
            fail("Expected rate limit");
        } catch (TranslationNetwork.HttpException expected) {
            assertEquals(60_000L, expected.retryAfterMs);
        }
        assertEquals(1, attempts.get());
    }

    @Test
    public void serviceUnavailableHonorsRetryAfterWithoutShortRetry() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            attempts.incrementAndGet();
            return response(503, "120");
        }).build();
        try {
            TranslationNetwork.execute(client, REQUEST);
            fail("Expected server cooldown");
        } catch (TranslationNetwork.HttpException expected) {
            assertEquals(120_000L, expected.retryAfterMs);
        }
        assertEquals(1, attempts.get());
    }

    @Test
    public void transientServerErrorsKeepBoundedRetries() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            int attempt = attempts.incrementAndGet();
            return response(attempt < 3 ? 500 : 200, null);
        }).build();
        try (Response response = TranslationNetwork.execute(client, REQUEST)) {
            assertEquals(200, response.code());
        }
        assertEquals(3, attempts.get());
    }

    @Test
    public void parsesHttpDateRetryAfter() {
        try (Response response = response(429, "Thu, 01 Jan 1970 00:01:00 GMT")) {
            assertEquals(59_000L, TranslationRetryAfter.delayMillis(response, 1_000L));
            assertEquals(0L, TranslationRetryAfter.delayMillis(response, 61_000L));
        }
    }

    @Test
    public void invalidAndNegativeRetryAfterDoNotOverflow() {
        try (Response response = response(429, "invalid")) {
            assertEquals(0L, TranslationRetryAfter.delayMillis(response, 0L));
        }
        try (Response response = response(429, "-1")) {
            assertEquals(0L, TranslationRetryAfter.delayMillis(response, 0L));
        }
    }

    private static Response response(int code, String retryAfter) {
        Response.Builder builder = new Response.Builder().request(REQUEST)
                .protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body(ResponseBody.create(MediaType.parse("application/json"), "{}"));
        if (retryAfter != null) {
            builder.header("Retry-After", retryAfter);
        }
        return builder.build();
    }
}
