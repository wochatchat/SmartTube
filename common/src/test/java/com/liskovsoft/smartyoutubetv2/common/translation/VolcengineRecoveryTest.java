package com.liskovsoft.smartyoutubetv2.common.translation;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VolcengineRecoveryTest {
    @Test
    public void retriesEchoWithDetectedSourceLanguageOnce() throws Exception {
        List<String> payloads = new ArrayList<>();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            Buffer buffer = new Buffer();
            chain.request().body().writeTo(buffer);
            payloads.add(buffer.readUtf8());
            String text = payloads.size() == 1 ? "你好" : "Hello";
            String json = "{\"base_resp\":{\"status_code\":0},\"detected_language\":\"zh\","
                    + "\"translation\":\"" + text + "\"}";
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(ResponseBody.create(MediaType.parse("application/json"), json)).build();
        }).build();

        assertEquals(Arrays.asList("Hello"), new VolcengineTranslateEngine(client)
                .translate(Arrays.asList("你好"), "en"));
        assertEquals(2, payloads.size());
        assertTrue(payloads.get(0).contains("\"source_language\":\"auto\""));
        assertTrue(payloads.get(1).contains("\"source_language\":\"zh\""));
    }

    @Test
    public void doesNotRetryTextAlreadyInTargetLanguage() throws Exception {
        List<String> paths = new ArrayList<>();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
            paths.add(chain.request().url().encodedPath());
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(ResponseBody.create(
                            MediaType.parse("application/json"),
                            "{\"base_resp\":{\"status_code\":0},\"detected_language\":\"en\","
                                    + "\"translation\":\"Hello\"}")).build();
        }).build();

        assertEquals(Arrays.asList("Hello"), new VolcengineTranslateEngine(client)
                .translate(Arrays.asList("Hello"), "en"));
        assertEquals(Arrays.asList("/crx/translate/v1/"), paths);
    }
}
