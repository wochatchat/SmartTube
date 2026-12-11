package com.liskovsoft.smartyoutubetv2.common.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class TranslationEngineProtocolTest {
    @Test
    public void googleParsesSegmentsInOrder() throws Exception {
        assertEquals("你好世界", GoogleFreeEngine.parseTranslated(
                "[[[\"你好\",\"Hello\",null,null,1],[\"世界\",\"world\",null,null,1]],null,\"en\"]"));
    }

    @Test
    public void googleRejectsEmptyResponse() {
        assertThrowsIOException(() -> GoogleFreeEngine.parseTranslated("[]"));
    }

    @Test
    public void microsoftParsesOrderedBatch() throws Exception {
        List<String> originals = Arrays.asList("Hello", "Good morning");
        String json = "[{\"translations\":[{\"text\":\"你好\",\"to\":\"zh-Hans\"}]},"
                + "{\"translations\":[{\"text\":\"早上好\",\"to\":\"zh-Hans\"}]}]";
        assertEquals(Arrays.asList("你好", "早上好"),
                MicrosoftTranslateEngine.parseResponse(json, originals));
    }

    @Test
    public void microsoftRejectsWrongBatchSize() {
        assertThrowsIOException(() -> MicrosoftTranslateEngine.parseResponse(
                "[{\"translations\":[{\"text\":\"你好\"}]}]",
                Arrays.asList("a", "b")));
    }

    @Test
    public void microsoftMapsChineseTargets() {
        assertEquals("zh-Hans", MicrosoftTranslateEngine.normalizeTarget("zh_CN"));
        assertEquals("zh-Hant", MicrosoftTranslateEngine.normalizeTarget("zh-TW"));
        assertEquals("de", MicrosoftTranslateEngine.normalizeTarget("de"));
    }

    @Test
    public void volcengineParsesTranslationAndMapsSimplifiedChinese() throws Exception {
        assertEquals("你好", VolcengineTranslateEngine.parseResponse(
                "{\"base_resp\":{\"status_code\":0},\"translation\":\"你好\"}"));
        assertEquals("zh", VolcengineTranslateEngine.targetCode("zh-CN"));
        assertEquals("zh-Hant", VolcengineTranslateEngine.targetCode("zh-TW"));
        assertEquals("zh-Hant", VolcengineTranslateEngine.targetCode("zh_HK"));
        assertEquals("en", VolcengineTranslateEngine.targetCode("en"));
    }

    @Test
    public void volcengineRejectsProviderError() {
        assertThrowsIOException(() -> VolcengineTranslateEngine.parseResponse(
                "{\"base_resp\":{\"status_code\":1001},\"translation\":\"\"}"));
    }

    @Test
    public void google2PreservesLineBreaksAndProtectedTokens() throws Exception {
        List<String> originals = Arrays.asList("Hello\nSee https://example.com at 1:23");
        String response = "[[\"你好<br>查看 <i0>__NEWTUBE_SPAN_0__</i0> 在 "
                + "<i1>__NEWTUBE_SPAN_1__</i1>\"],[\"en\"]]";
        assertEquals(Arrays.asList("你好\n查看 https://example.com 在 1:23"),
                Google2TranslateEngine.parseResponse(response, originals));
        assertEquals("zh-CN", Google2TranslateEngine.googleTarget("zh_CN"));
        assertEquals("zh-TW", Google2TranslateEngine.googleTarget("zh-TW"));
    }

    @Test
    public void google2RejectsChangedProtectedTokens() {
        List<String> originals = Arrays.asList("See https://example.com");
        assertThrowsIOException(() -> Google2TranslateEngine.parseResponse(
                "[[\"查看\"],[\"en\"]]", originals));
    }

    @Test
    public void managerSplitsLongTextAtReadableBoundary() {
        String value = repeat("word ", 1000);
        List<String> parts = TranslationManager.splitText(value);
        assertEquals(value, join(parts));
        for (String part : parts) {
            assertTrue(part.length() <= 4500);
        }
    }

    @Test
    public void splitterPreservesCommentWhitespaceAndEmoji() {
        String value = "alpha  beta\n\ngamma 😀 delta";
        List<String> parts = TranslationTextSplitter.splitForDisplay(value, 8);
        assertTrue(parts.size() > 1);
        assertEquals(value, join(parts));
        for (String part : parts) {
            assertTrue(hasWellFormedSurrogates(part));
        }
    }

    @Test
    public void splitterMapsTranslatedTextToSourceParts() {
        String translated = "这是 一段译文\n继续这里";
        List<String> parts = TranslationTextSplitter.splitBySourceLengths(
                translated, new int[]{5, 4, 3});
        assertEquals(3, parts.size());
        assertEquals(translated, join(parts));
        for (String part : parts) {
            assertTrue(hasWellFormedSurrogates(part));
        }
    }

    @Test
    public void managerKeepsEmojiWholeAtRequestLimit() {
        String value = repeat("a", 4499) + "😀" + repeat("b", 4500);
        List<String> parts = TranslationManager.splitText(value);
        assertEquals(value, join(parts));
        for (String part : parts) {
            assertTrue(part.length() <= 4500);
            assertTrue(hasWellFormedSurrogates(part));
        }
    }

    @Test
    public void managerKeepsWindowsNewlinesWholeAtRequestLimit() {
        String value = repeat("a", 4499) + "\r\n" + repeat("b", 4500);
        List<String> parts = TranslationManager.splitText(value);
        assertEquals(value, join(parts));
        for (String part : parts) {
            assertTrue(part.length() <= 4500);
            assertTrue(!part.endsWith("\r"));
            assertTrue(!part.startsWith("\n"));
        }
    }

    @Test
    public void splitterKeepsShortEmojiTranslationWhole() {
        List<String> parts = TranslationTextSplitter.splitBySourceLengths("😀", new int[]{1, 1});
        assertEquals(2, parts.size());
        assertEquals("😀", join(parts));
        for (String part : parts) {
            assertTrue(hasWellFormedSurrogates(part));
        }
    }

    @Test
    public void splitterKeepsShortWindowsNewlineWhole() {
        List<String> parts = TranslationTextSplitter.splitBySourceLengths("\r\n", new int[]{1, 1});
        assertEquals(2, parts.size());
        assertEquals("\r\n", join(parts));
        assertTrue(!parts.get(0).endsWith("\r"));
    }

    @Test
    public void managerNormalizesLocaleSeparators() {
        assertEquals("zh-CN", TranslationManager.normalizeLanguage(" zh_CN "));
    }

    private static boolean hasWellFormedSurrogates(String value) {
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isHighSurrogate(current)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i))) {
                    return false;
                }
            } else if (Character.isLowSurrogate(current)) {
                return false;
            }
        }
        return true;
    }

    private static String repeat(String value, int count) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < count; i++) {
            result.append(value);
        }
        return result.toString();
    }

    private static String join(List<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            result.append(value);
        }
        return result.toString();
    }

    private static void assertThrowsIOException(ThrowingRunnable action) {
        try {
            action.run();
            fail("Expected IOException");
        } catch (IOException expected) {
            // Expected protocol rejection.
        } catch (Exception unexpected) {
            fail("Expected IOException but got " + unexpected);
        }
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
