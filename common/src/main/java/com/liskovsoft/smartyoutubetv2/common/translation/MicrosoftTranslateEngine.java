package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Microsoft Edge's public web batch translation endpoint. */
public final class MicrosoftTranslateEngine implements TranslationEngine {
    private static final String ENDPOINT = "https://edge.microsoft.com/translate/translatetext";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private final OkHttpClient mClient;

    public MicrosoftTranslateEngine(@NonNull OkHttpClient client) {
        mClient = client;
    }

    @NonNull
    @Override
    public List<String> translate(@NonNull List<String> texts, @NonNull String targetLanguage)
            throws IOException {
        if (texts.isEmpty()) {
            return new ArrayList<>();
        }
        StringBuilder payload = new StringBuilder("[");
        for (int i = 0; i < texts.size(); i++) {
            if (i > 0) {
                payload.append(',');
            }
            payload.append('"').append(escapeJson(texts.get(i) != null ? texts.get(i) : "")).append('"');
        }
        payload.append(']');
        String url = ENDPOINT + "?from=&to=" + encodeTarget(targetLanguage)
                + "&isEnterpriseClient=false";
        Request request = new Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "SmartTube/translation")
                .post(RequestBody.create(JSON, payload.toString()))
                .build();
        try (Response response = TranslationNetwork.execute(mClient, request)) {
            if (!response.isSuccessful()) {
                throw new IOException("Microsoft translation HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Microsoft translation empty response");
            }
            return parseResponse(body.string(), texts);
        }
    }

    @NonNull
    static List<String> parseResponse(@NonNull String json, @NonNull List<String> originals)
            throws IOException {
        List<?> response = TranslationJson.array(TranslationJson.parse(json));
        if (response.size() != originals.size()) {
            throw new IOException("Microsoft response item count mismatch");
        }
        List<String> result = new ArrayList<>(originals.size());
        for (int i = 0; i < response.size(); i++) {
            java.util.Map<?, ?> item = TranslationJson.object(response.get(i));
            List<?> translations = TranslationJson.array(item.get("translations"));
            if (translations.isEmpty()) {
                throw new IOException("Microsoft response has no translations");
            }
            java.util.Map<?, ?> first = TranslationJson.object(translations.get(0));
            String value = TranslationJson.stringOrEmpty(first.get("text"));
            if (value.isEmpty() && originals.get(i) != null && !originals.get(i).isEmpty()) {
                throw new IOException("Microsoft response contains empty text");
            }
            result.add(value);
        }
        return result;
    }

    private static String escapeJson(@NonNull String value) {
        StringBuilder result = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            switch (current) {
                case '\\': result.append("\\\\"); break;
                case '"': result.append("\\\""); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default: result.append(current);
            }
        }
        return result.toString();
    }

    @Override
    public String detectLanguage(@NonNull String text) {
        return null;
    }

    @NonNull
    @Override
    public String id() {
        return "microsoft-edge";
    }

    @NonNull
    static String normalizeTarget(@NonNull String language) {
        String normalized = language.replace('_', '-').trim();
        if ("zh".equalsIgnoreCase(normalized) || "zh-CN".equalsIgnoreCase(normalized)
                || "zh-Hans".equalsIgnoreCase(normalized)) {
            return "zh-Hans";
        }
        if ("zh-TW".equalsIgnoreCase(normalized) || "zh-HK".equalsIgnoreCase(normalized)
                || "zh-Hant".equalsIgnoreCase(normalized)) {
            return "zh-Hant";
        }
        return normalized;
    }

    private static String encodeTarget(String language) {
        try {
            return URLEncoder.encode(normalizeTarget(language), "UTF-8");
        } catch (java.io.UnsupportedEncodingException error) {
            throw new IllegalStateException(error);
        }
    }
}
