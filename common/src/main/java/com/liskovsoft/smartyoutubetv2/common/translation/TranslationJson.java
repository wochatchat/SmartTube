package com.liskovsoft.smartyoutubetv2.common.translation;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small dependency-free JSON reader for provider response validation. */
final class TranslationJson {
    private TranslationJson() {
    }

    @NonNull
    static Object parse(@NonNull String json) throws IOException {
        Parser parser = new Parser(json);
        Object result = parser.readValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd()) {
            throw new IOException("unexpected JSON data");
        }
        return result;
    }

    @NonNull
    static List<?> array(Object value) throws IOException {
        if (!(value instanceof List)) {
            throw new IOException("JSON value is not an array");
        }
        return (List<?>) value;
    }

    @NonNull
    static Map<?, ?> object(Object value) throws IOException {
        if (!(value instanceof Map)) {
            throw new IOException("JSON value is not an object");
        }
        return (Map<?, ?>) value;
    }

    @NonNull
    static String stringOrEmpty(Object value) throws IOException {
        if (value == null) {
            return "";
        }
        if (!(value instanceof String)) {
            throw new IOException("JSON value is not a string");
        }
        return (String) value;
    }

    private static final class Parser {
        private final String input;
        private int position;

        Parser(String input) {
            this.input = input;
        }

        Object readValue() throws IOException {
            skipWhitespace();
            if (isAtEnd()) {
                throw new IOException("empty JSON");
            }
            char current = input.charAt(position);
            if (current == '[') {
                return readArray();
            }
            if (current == '{') {
                return readObject();
            }
            if (current == '"') {
                return readString();
            }
            if (current == 't' && consume("true")) {
                return Boolean.TRUE;
            }
            if (current == 'f' && consume("false")) {
                return Boolean.FALSE;
            }
            if (current == 'n' && consume("null")) {
                return null;
            }
            return readNumber();
        }

        List<Object> readArray() throws IOException {
            expect('[');
            List<Object> result = new ArrayList<>();
            skipWhitespace();
            if (consumeChar(']')) {
                return result;
            }
            while (true) {
                result.add(readValue());
                skipWhitespace();
                if (consumeChar(']')) {
                    return result;
                }
                expect(',');
            }
        }

        Map<String, Object> readObject() throws IOException {
            expect('{');
            Map<String, Object> result = new LinkedHashMap<>();
            skipWhitespace();
            if (consumeChar('}')) {
                return result;
            }
            while (true) {
                skipWhitespace();
                if (isAtEnd() || input.charAt(position) != '"') {
                    throw new IOException("JSON object key is not a string");
                }
                String key = readString();
                skipWhitespace();
                expect(':');
                result.put(key, readValue());
                skipWhitespace();
                if (consumeChar('}')) {
                    return result;
                }
                expect(',');
            }
        }

        String readString() throws IOException {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (!isAtEnd()) {
                char current = input.charAt(position++);
                if (current == '"') {
                    return result.toString();
                }
                if (current < 0x20) {
                    throw new IOException("JSON string contains a control character");
                }
                if (current != '\\') {
                    result.append(current);
                    continue;
                }
                if (isAtEnd()) {
                    throw new IOException("unfinished JSON escape");
                }
                char escaped = input.charAt(position++);
                switch (escaped) {
                    case '"':
                    case '\\':
                    case '/':
                        result.append(escaped);
                        break;
                    case 'b':
                        result.append('\b');
                        break;
                    case 'f':
                        result.append('\f');
                        break;
                    case 'n':
                        result.append('\n');
                        break;
                    case 'r':
                        result.append('\r');
                        break;
                    case 't':
                        result.append('\t');
                        break;
                    case 'u':
                        result.append(readUnicodeEscape());
                        break;
                    default:
                        throw new IOException("invalid JSON escape");
                }
            }
            throw new IOException("unfinished JSON string");
        }

        Number readNumber() throws IOException {
            int start = position;
            if (consumeChar('-')) {
                // Sign consumed.
            }
            readDigits();
            if (consumeChar('.')) {
                readDigits();
            }
            if (consumeChar('e') || consumeChar('E')) {
                consumeChar('+');
                consumeChar('-');
                readDigits();
            }
            if (start == position) {
                throw new IOException("invalid JSON value");
            }
            String number = input.substring(start, position);
            try {
                return number.indexOf('.') >= 0 || number.indexOf('e') >= 0
                        || number.indexOf('E') >= 0
                        ? Double.valueOf(number) : Long.valueOf(number);
            } catch (NumberFormatException error) {
                throw new IOException("invalid JSON number", error);
            }
        }

        void readDigits() throws IOException {
            int start = position;
            while (!isAtEnd() && Character.isDigit(input.charAt(position))) {
                position++;
            }
            if (start == position) {
                throw new IOException("JSON number has no digits");
            }
        }

        char readUnicodeEscape() throws IOException {
            if (position + 4 > input.length()) {
                throw new IOException("short JSON unicode escape");
            }
            String hex = input.substring(position, position + 4);
            position += 4;
            try {
                return (char) Integer.parseInt(hex, 16);
            } catch (NumberFormatException error) {
                throw new IOException("invalid JSON unicode escape", error);
            }
        }

        void expect(char expected) throws IOException {
            if (!consumeChar(expected)) {
                throw new IOException("expected JSON character " + expected);
            }
        }

        boolean consume(String value) {
            if (input.regionMatches(position, value, 0, value.length())) {
                position += value.length();
                return true;
            }
            return false;
        }

        boolean consumeChar(char value) {
            if (!isAtEnd() && input.charAt(position) == value) {
                position++;
                return true;
            }
            return false;
        }

        void skipWhitespace() {
            while (!isAtEnd() && Character.isWhitespace(input.charAt(position))) {
                position++;
            }
        }

        boolean isAtEnd() {
            return position >= input.length();
        }
    }
}
