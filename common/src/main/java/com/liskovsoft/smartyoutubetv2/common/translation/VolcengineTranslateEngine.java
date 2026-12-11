package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Experimental adapter for Volcengine's web translation endpoint. */
public final class VolcengineTranslateEngine implements TranslationEngine {
    static final String ENDPOINT = "https://translate.volcengine.com/crx/translate/v1/";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final OkHttpClient mClient;

    public VolcengineTranslateEngine(@NonNull OkHttpClient client) {
        mClient = client;
    }

    @NonNull
    @Override
    public List<String> translate(@NonNull List<String> texts, @NonNull String targetLanguage)
            throws IOException {
        List<String> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            result.add(translateOne(text != null ? text : "", targetLanguage));
        }
        return result;
    }

    @NonNull
    private String translateOne(@NonNull String text, @NonNull String targetLanguage)
            throws IOException {
        if (text.isEmpty()) {
            return text;
        }
        String target = targetCode(targetLanguage);
        String json = requestTranslation(text, "auto", target);
        String translated = parseResponse(json);
        if (text.equals(translated)) {
            Map<?, ?> response = TranslationJson.object(TranslationJson.parse(json));
            String detected = TranslationJson.stringOrEmpty(response.get("detected_language"));
            if (!detected.isEmpty() && !"auto".equalsIgnoreCase(detected)
                    && !targetCode(detected).equalsIgnoreCase(target)) {
                // Some auto-detect responses echo the input despite detecting its source language.
                translated = parseResponse(requestTranslation(text, detected, target));
            }
        }
        return translated;
    }

    @NonNull
    private String requestTranslation(@NonNull String text, @NonNull String source,
                                      @NonNull String target) throws IOException {
        String payload = "{\"source_language\":" + quoteJson(source) + ",\"target_language\":"
                + quoteJson(target) + ",\"text\":" + quoteJson(text) + "}";
        Request request = new Request.Builder()
                .url(ENDPOINT)
                .header("Accept", "application/json")
                .header("User-Agent", "SmartTube/translation")
                .post(RequestBody.create(JSON, payload))
                .build();
        try (Response response = TranslationNetwork.execute(mClient, request)) {
            if (!response.isSuccessful()) {
                throw new IOException("Volcengine translation HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Volcengine translation empty response");
            }
            return body.string();
        }
    }

    @NonNull
    static String parseResponse(@NonNull String json) throws IOException {
        Map<?, ?> response = TranslationJson.object(TranslationJson.parse(json));
        Object baseValue = response.get("base_resp");
        if (baseValue != null) {
            Map<?, ?> base = TranslationJson.object(baseValue);
            Object statusValue = base.get("status_code");
            if (statusValue instanceof Number && ((Number) statusValue).intValue() != 0) {
                throw new IOException("Volcengine response status "
                        + ((Number) statusValue).intValue());
            }
            if (statusValue != null && !(statusValue instanceof Number)) {
                throw new IOException("Volcengine response has invalid status");
            }
        }
        String translation = TranslationJson.stringOrEmpty(response.get("translation"));
        if (translation.trim().isEmpty()) {
            throw new IOException("Volcengine response contains no translation");
        }
        return translation;
    }

    @NonNull
    static String targetCode(@NonNull String language) {
        String normalized = language.replace('_', '-').trim();
        if ("zh".equalsIgnoreCase(normalized)
                || "zh-CN".equalsIgnoreCase(normalized)
                || "zh-Hans".equalsIgnoreCase(normalized)) {
            return "zh";
        }
        if ("zh-TW".equalsIgnoreCase(normalized)
                || "zh-HK".equalsIgnoreCase(normalized)
                || "zh-Hant".equalsIgnoreCase(normalized)) {
            return "zh-Hant";
        }
        return normalized;
    }

    @NonNull
    private static String quoteJson(@NonNull String value) {
        StringBuilder result = new StringBuilder(value.length() + 16).append('"');
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            switch (current) {
                case '"': result.append("\\\""); break;
                case '\\': result.append("\\\\"); break;
                case '\b': result.append("\\b"); break;
                case '\f': result.append("\\f"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default:
                    if (current < 0x20) {
                        result.append("\\u00");
                        result.append("0123456789abcdef".charAt((current >> 4) & 0x0f));
                        result.append("0123456789abcdef".charAt(current & 0x0f));
                    } else {
                        result.append(current);
                    }
            }
        }
        return result.append('"').toString();
    }

    @Override
    public String detectLanguage(@NonNull String text) {
        return null;
    }

    @NonNull
    @Override
    public String id() {
        return "volcengine-web-v2";
    }
}
