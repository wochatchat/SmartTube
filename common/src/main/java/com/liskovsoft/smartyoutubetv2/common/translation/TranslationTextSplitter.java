package com.liskovsoft.smartyoutubetv2.common.translation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Splits complete comment translations back into TV-sized pieces without dropping text.
 */
public final class TranslationTextSplitter {
    private TranslationTextSplitter() {
    }

    public static List<String> splitForDisplay(String value, int maxLength) {
        if (value == null || value.length() <= Math.max(1, maxLength)) {
            return Collections.singletonList(value);
        }

        int limit = Math.max(1, maxLength);
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < value.length()) {
            int hardEnd = Math.min(value.length(), start + limit);
            int end = hardEnd;
            if (hardEnd < value.length()) {
                int minReadable = Math.min(hardEnd,
                        start + Math.max(1, limit / 2));
                end = readableBoundary(value, start, hardEnd, minReadable, hardEnd);
            }
            if (end <= start) {
                end = hardEnd;
            }
            end = safeBoundary(value, start, end, start + 1, value.length());
            if (end <= start) {
                end = nextCodePointEnd(value, start, value.length());
            }
            result.add(value.substring(start, end));
            start = end;
        }
        return result;
    }

    public static List<String> splitBySourceLengths(String value, int[] sourcePartLengths) {
        if (value == null || sourcePartLengths == null || sourcePartLengths.length <= 1) {
            return Collections.singletonList(value);
        }

        long totalSourceLength = 0;
        for (int length : sourcePartLengths) {
            totalSourceLength += Math.max(0, length);
        }
        if (totalSourceLength == 0) {
            return splitEvenly(value, sourcePartLengths.length);
        }

        List<String> result = new ArrayList<>();
        int start = 0;
        long remainingSourceLength = totalSourceLength;
        for (int i = 0; i < sourcePartLengths.length - 1; i++) {
            int remainingParts = sourcePartLengths.length - i - 1;
            int remainingTextLength = value.length() - start;
            int minEnd = remainingTextLength >= remainingParts + 1 ? start + 1 : start;
            int maxEnd = remainingTextLength >= remainingParts + 1
                    ? value.length() - remainingParts : value.length();
            int weight = Math.max(0, sourcePartLengths[i]);
            int suggested = start + (int) Math.round((double) remainingTextLength
                    * weight / Math.max(1L, remainingSourceLength));
            int end = readableBoundary(value, start, suggested, minEnd, maxEnd);
            result.add(value.substring(start, end));
            start = end;
            remainingSourceLength -= weight;
        }
        result.add(value.substring(start));
        return result;
    }

    private static List<String> splitEvenly(String value, int count) {
        List<String> result = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < count - 1; i++) {
            int remainingParts = count - i - 1;
            int remainingLength = value.length() - start;
            int minEnd = remainingLength >= remainingParts + 1 ? start + 1 : start;
            int maxEnd = remainingLength >= remainingParts + 1
                    ? value.length() - remainingParts : value.length();
            int suggested = start + remainingLength / (remainingParts + 1);
            int end = readableBoundary(value, start, suggested, minEnd, maxEnd);
            result.add(value.substring(start, end));
            start = end;
        }
        result.add(value.substring(start));
        return result;
    }

    private static int readableBoundary(String value, int segmentStart,
                                        int suggested, int min, int max) {
        int end = Math.max(min, Math.min(max, suggested));
        int searchStart = Math.max(min, end - Math.max(8, (end - min) / 2));
        for (int i = end - 1; i >= searchStart; i--) {
            char current = value.charAt(i);
            if (current == '\n' || current == ' ' || current == '\t') {
                end = i + 1;
                break;
            }
        }
        return safeBoundary(value, segmentStart, end, min, max);
    }

    private static int safeBoundary(String value, int segmentStart,
                                    int end, int min, int max) {
        end = Math.max(min, Math.min(max, end));
        if (end > segmentStart && end < value.length()
                && Character.isHighSurrogate(value.charAt(end - 1))
                && Character.isLowSurrogate(value.charAt(end))) {
            if (end + 1 <= max) {
                end++;
            } else if (end - 1 >= segmentStart) {
                // A short translation can have fewer code points than source parts.
                // Empty parts are preferable to splitting a surrogate pair.
                end--;
            }
        }
        if (end > segmentStart && end < value.length()
                && value.charAt(end - 1) == '\r' && value.charAt(end) == '\n') {
            end = end + 1 <= max ? end + 1 : end - 1;
        }
        return end;
    }

    private static int nextCodePointEnd(String value, int start, int max) {
        int end = Math.min(max, start + 1);
        if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))
                && Character.isLowSurrogate(value.charAt(end))) {
            end++;
        }
        return end;
    }
}
