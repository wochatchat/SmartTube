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
    public void managerSplitsLongTextAtReadableBoundary() {
        String value = repeat("word ", 1000);
        List<String> parts = TranslationManager.splitText(value);
        assertEquals(value, join(parts));
        for (String part : parts) {
            assertTrue(part.length() <= 4501);
        }
    }

    @Test
    public void managerNormalizesLocaleSeparators() {
        assertEquals("zh-CN", TranslationManager.normalizeLanguage(" zh_CN "));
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
