package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Google Translate web endpoint. It requires no user API key. */
public final class GoogleFreeEngine implements TranslationEngine {
    private static final String ENDPOINT = "https://translate.googleapis.com/translate_a/single";
    private static final int MAX_TEXT_LENGTH = 4500;
    private final OkHttpClient mClient;

    public GoogleFreeEngine(@NonNull OkHttpClient client) {
        mClient = client;
    }

    @NonNull
    @Override
    public List<String> translate(@NonNull List<String> texts, @NonNull String targetLanguage)
            throws IOException {
        List<String> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            result.add(translateOne(text, targetLanguage));
        }
        return result;
    }

    @NonNull
    private String translateOne(String text, String targetLanguage) throws IOException {
        if (text.isEmpty()) {
            return text;
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }
        String url = ENDPOINT + "?client=gtx&sl=auto&tl=" + encode(targetLanguage)
                + "&dt=t&q=" + encode(text);
        Request request = new Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "SmartTube/translation")
                .build();
        try (Response response = TranslationNetwork.execute(mClient, request)) {
            if (!response.isSuccessful()) {
                throw new IOException("Google translation HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Google translation empty response");
            }
            return parseTranslated(body.string());
        }
    }

    @NonNull
    static String parseTranslated(@NonNull String json) throws IOException {
        try {
            JSONArray rows = new JSONArray(json).optJSONArray(0);
            if (rows == null) {
                throw new IOException("Google response has no segments");
            }
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < rows.length(); i++) {
                JSONArray segment = rows.optJSONArray(i);
                if (segment != null) {
                    String value = segment.optString(0, "");
                    if (!value.isEmpty()) {
                        result.append(value);
                    }
                }
            }
            if (result.length() == 0) {
                throw new IOException("Google response has no text");
            }
            return result.toString();
        } catch (JSONException error) {
            throw new IOException("invalid Google translation response", error);
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException error) {
            throw new IllegalStateException(error);
        }
    }

    @Override
    public String detectLanguage(@NonNull String text) {
        return null;
    }

    @NonNull
    @Override
    public String id() {
        return "google-free";
    }
}
