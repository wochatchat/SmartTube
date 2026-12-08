package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Experimental adapter for Google's translateHtml web-client protocol. */
public final class Google2TranslateEngine implements TranslationEngine {
    private static final MediaType JSON_PROTOBUF = MediaType.parse("application/json+protobuf");
    private static final Pattern BREAK_TAG = Pattern.compile(
            "<br\\s*/?>[\\t ]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTITY = Pattern.compile(
            "&(#(?:x[0-9a-f]+|[0-9]+)|[a-z]+);", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLACEHOLDER = Pattern.compile(
            "<(/?)i(\\d+)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MARKER = Pattern.compile("__NEWTUBE_SPAN_(\\d+)__");
    private static final Pattern MARKER_TAG = Pattern.compile(
            "<i(\\d+)>(__NEWTUBE_SPAN_(\\d+)__)</i(\\d+)>",
            Pattern.CASE_INSENSITIVE);

    private final OkHttpClient mClient;

    public Google2TranslateEngine(@NonNull OkHttpClient client) {
        mClient = client;
    }

    @NonNull
    @Override
    public List<String> translate(@NonNull List<String> texts, @NonNull String targetLanguage)
            throws IOException {
        if (texts.isEmpty()) {
            return new ArrayList<>();
        }
        StringBuilder requestTexts = new StringBuilder("[");
        for (int i = 0; i < texts.size(); i++) {
            if (i > 0) {
                requestTexts.append(',');
            }
            ProtectedText protectedText = protectText(texts.get(i) != null ? texts.get(i) : "");
            requestTexts.append(quoteJson(encodeHtml(protectedText.text)));
        }
        requestTexts.append(']');
        String payload = "[[" + requestTexts + ",\"auto\","
                + quoteJson(googleTarget(targetLanguage)) + "],\"wt_lib\"]";
        Request request = new Request.Builder()
                .url(Google2Config.ENDPOINT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json+protobuf")
                .header("X-Goog-API-Key", Google2Config.API_KEY)
                .header("User-Agent", "SmartTube/translation")
                .post(RequestBody.create(JSON_PROTOBUF, payload))
                .build();
        try (Response response = TranslationNetwork.execute(mClient, request)) {
            if (!response.isSuccessful()) {
                throw new IOException("Google2 translation HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Google2 translation empty response");
            }
            return parseResponse(body.string(), texts);
        }
    }

    @NonNull
    static List<String> parseResponse(@NonNull String json, @NonNull List<String> originals)
            throws IOException {
        List<?> response = TranslationJson.array(TranslationJson.parse(json));
        if (response.size() < 2) {
            throw new IOException("Google2 response has an unexpected batch shape");
        }
        List<?> translations = TranslationJson.array(response.get(0));
        List<?> detectedLanguages = TranslationJson.array(response.get(1));
        if (translations.size() != originals.size()
                || detectedLanguages.size() != originals.size()) {
            throw new IOException("Google2 response has an unexpected batch shape");
        }
        List<String> result = new ArrayList<>(originals.size());
        for (int i = 0; i < originals.size(); i++) {
            String original = originals.get(i) != null ? originals.get(i) : "";
            ProtectedText protectedText = protectText(original);
            String translated = normalizeEncodedMarkerTags(
                    TranslationJson.stringOrEmpty(translations.get(i)));
            String expectedPlaceholders = placeholderSignature(encodeHtml(protectedText.text));
            if (!expectedPlaceholders.isEmpty()
                    && !expectedPlaceholders.equals(placeholderSignature(translated))) {
                throw new IOException("Google2 response changed HTML placeholders");
            }
            translated = restoreMarkers(decodeHtml(translated), protectedText);
            if (!original.isEmpty() && translated.trim().isEmpty()) {
                throw new IOException("Google2 response contains empty text");
            }
            result.add(translated);
        }
        return result;
    }

    @NonNull
    static String encodeHtml(@NonNull String text) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        Matcher marker = MARKER.matcher(normalized);
        StringBuilder result = new StringBuilder(normalized.length() + 16);
        int offset = 0;
        while (marker.find()) {
            appendEscaped(result, normalized.substring(offset, marker.start()));
            String id = marker.group(1);
            result.append("<i").append(id).append('>')
                    .append(escapeHtml(marker.group()))
                    .append("</i").append(id).append('>');
            offset = marker.end();
        }
        appendEscaped(result, normalized.substring(offset));
        return result.toString();
    }

    private static void appendEscaped(@NonNull StringBuilder result, @NonNull String text) {
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (current == '\n') {
                result.append("<br>");
            } else {
                appendEscapedChar(result, current);
            }
        }
    }

    @NonNull
    private static String escapeHtml(@NonNull String text) {
        StringBuilder result = new StringBuilder(text.length() + 16);
        appendEscaped(result, text);
        return result.toString();
    }

    private static void appendEscapedChar(@NonNull StringBuilder result, char value) {
        switch (value) {
            case '&': result.append("&amp;"); break;
            case '<': result.append("&lt;"); break;
            case '>': result.append("&gt;"); break;
            case '"': result.append("&quot;"); break;
            case '\'': result.append("&#39;"); break;
            default: result.append(value);
        }
    }

    @NonNull
    static String decodeHtml(@NonNull String text) {
        String withLineBreaks = BREAK_TAG.matcher(text).replaceAll("\n");
        Matcher matcher = ENTITY.matcher(withLineBreaks);
        StringBuffer result = new StringBuffer(withLineBreaks.length());
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(
                    decodeEntity(matcher.group(1))));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    @NonNull
    private static String decodeEntity(@NonNull String entity) {
        String lower = entity.toLowerCase(Locale.US);
        if ("amp".equals(lower)) {
            return "&";
        }
        if ("lt".equals(lower)) {
            return "<";
        }
        if ("gt".equals(lower)) {
            return ">";
        }
        if ("quot".equals(lower)) {
            return "\"";
        }
        if ("apos".equals(lower) || "#39".equals(lower) || "#x27".equals(lower)) {
            return "'";
        }
        if ("nbsp".equals(lower)) {
            return " ";
        }
        try {
            int radix = lower.startsWith("#x") ? 16 : 10;
            String digits = lower.startsWith("#")
                    ? lower.substring(lower.startsWith("#x") ? 2 : 1) : "";
            if (!digits.isEmpty()) {
                int codePoint = Integer.parseInt(digits, radix);
                if (codePoint >= 0 && codePoint <= 0xFFFF) {
                    return String.valueOf((char) codePoint);
                }
                if (Character.isValidCodePoint(codePoint)) {
                    int value = codePoint - 0x10000;
                    char high = (char) (0xD800 + (value >> 10));
                    char low = (char) (0xDC00 + (value & 0x3FF));
                    return new String(new char[] {high, low});
                }
            }
        } catch (NumberFormatException ignored) {
            // Preserve unknown or malformed entities verbatim.
        }
        return "&" + entity + ";";
    }

    @NonNull
    private static String normalizeEncodedMarkerTags(@NonNull String value) {
        Pattern encoded = Pattern.compile(
                "&lt;i(\\d+)&gt;(__NEWTUBE_SPAN_(\\d+)__)&lt;/i(\\d+)&gt;",
                Pattern.CASE_INSENSITIVE);
        Matcher matcher = encoded.matcher(value);
        StringBuffer result = new StringBuffer(value.length());
        while (matcher.find()) {
            String openingId = matcher.group(1);
            String markerId = matcher.group(3);
            String closingId = matcher.group(4);
            if (openingId.equals(markerId) && openingId.equals(closingId)) {
                matcher.appendReplacement(result, Matcher.quoteReplacement(
                        "<i" + openingId + ">" + matcher.group(2) + "</i" + closingId + ">"));
            }
        }
        matcher.appendTail(result);
        return result.toString();
    }

    @NonNull
    private static String restoreMarkers(@NonNull String translated,
                                         @NonNull ProtectedText protectedText) throws IOException {
        Matcher tags = MARKER_TAG.matcher(translated);
        StringBuffer restored = new StringBuffer(translated.length());
        List<String> seen = new ArrayList<>(protectedText.values.size());
        while (tags.find()) {
            String openingId = tags.group(1);
            String markerId = tags.group(3);
            String closingId = tags.group(4);
            if (!openingId.equals(markerId) || !openingId.equals(closingId)
                    || !protectedText.values.containsKey(markerId) || seen.contains(markerId)) {
                throw new IOException("Google2 response changed protected text markers");
            }
            seen.add(markerId);
            String original = protectedText.values.get(markerId);
            tags.appendReplacement(restored, Matcher.quoteReplacement(original));
        }
        tags.appendTail(restored);
        if (seen.size() != protectedText.values.size()
                || !seen.containsAll(protectedText.values.keySet())) {
            throw new IOException("Google2 response lost protected text markers");
        }
        return restored.toString();
    }

    @NonNull
    private static String placeholderSignature(@NonNull String text) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        List<String> stack = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            String id = matcher.group(2);
            if (matcher.group(1).isEmpty()) {
                stack.add(id);
                tokens.add("o" + id);
            } else {
                if (stack.isEmpty() || !stack.remove(stack.size() - 1).equals(id)) {
                    return "invalid";
                }
                tokens.add("c" + id);
            }
        }
        if (!stack.isEmpty()) {
            return "invalid";
        }
        Collections.sort(tokens);
        StringBuilder result = new StringBuilder();
        for (String token : tokens) {
            result.append(token).append(';');
        }
        return result.toString();
    }

    @NonNull
    private static ProtectedText protectText(@NonNull String original) {
        String normalized = original.replace("\r\n", "\n").replace('\r', '\n');
        Pattern protectedTokens = Pattern.compile(
                "(?i)\\b(?:https?://|www\\.)[^\\s<>\\\"']+"
                        + "|(?<!\\d)(?:(?:\\d{1,2}:)?[0-5]?\\d):[0-5]\\d(?!\\d)"
                        + "|__NEWTUBE_SPAN_\\d+__");
        Matcher matcher = protectedTokens.matcher(normalized);
        StringBuilder result = new StringBuilder(normalized.length());
        Map<String, String> values = new java.util.LinkedHashMap<>();
        int offset = 0;
        int id = 0;
        while (matcher.find()) {
            result.append(normalized, offset, matcher.start());
            String markerId = Integer.toString(id++);
            String marker = "__NEWTUBE_SPAN_" + markerId + "__";
            values.put(markerId, matcher.group());
            result.append(marker);
            offset = matcher.end();
        }
        result.append(normalized, offset, normalized.length());
        return new ProtectedText(result.toString(), values);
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

    @NonNull
    static String googleTarget(@NonNull String language) {
        String normalized = language.replace('_', '-').trim();
        if ("zh".equalsIgnoreCase(normalized)
                || "zh-CN".equalsIgnoreCase(normalized)
                || "zh-Hans".equalsIgnoreCase(normalized)) {
            return "zh-CN";
        }
        if ("zh-TW".equalsIgnoreCase(normalized)
                || "zh-HK".equalsIgnoreCase(normalized)
                || "zh-Hant".equalsIgnoreCase(normalized)) {
            return "zh-TW";
        }
        return normalized;
    }

    @Override
    public String detectLanguage(@NonNull String text) {
        return null;
    }

    @NonNull
    @Override
    public String id() {
        return "google2-html";
    }

    private static final class ProtectedText {
        final String text;
        final Map<String, String> values;

        ProtectedText(String text, Map<String, String> values) {
            this.text = text;
            this.values = values;
        }
    }
}
