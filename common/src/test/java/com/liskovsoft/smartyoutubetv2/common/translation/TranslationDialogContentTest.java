package com.liskovsoft.smartyoutubetv2.common.translation;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public class TranslationDialogContentTest {
    private static final String ORIGINAL = "Hello\nhttps://example.com 1:23";
    private static final String TRANSLATED = "你好\nhttps://example.com 1:23";
    private TranslationManager mManager;
    private TranslationDialogContent mContent;

    @Before
    public void setUp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("smarttube_translation", Context.MODE_PRIVATE)
                .edit().clear().commit();
        Constructor<TranslationManager> constructor = TranslationManager.class
                .getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        mManager = constructor.newInstance(context);
        mManager.setEnabled(true);
        mManager.setTargetLanguage("zh-CN");
        Field cacheField = TranslationManager.class.getDeclaredField("mCache");
        cacheField.setAccessible(true);
        TranslationCache cache = (TranslationCache) cacheField.get(mManager);
        cache.put(mManager.getEngineId(), mManager.getTargetLanguage(), ORIGINAL, TRANSLATED);
        mContent = new TranslationDialogContent(mManager, ORIGINAL);
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void togglesOriginalAndTranslationWithoutAnotherRequest() {
        mContent.attach(() -> {});
        mContent.performAction();
        assertEquals(TranslationDialogContent.Action.LOADING, mContent.getAction());
        ShadowLooper.idleMainLooper();
        assertEquals(TRANSLATED, mContent.getText());
        assertEquals(TranslationDialogContent.Action.SHOW_ORIGINAL, mContent.getAction());
        mContent.performAction();
        assertEquals(ORIGINAL, mContent.getText());
        assertEquals(TranslationDialogContent.Action.SHOW_TRANSLATED, mContent.getAction());
        mContent.performAction();
        assertEquals(TRANSLATED, mContent.getText());
        // Preference state always serializes the original description.
        assertEquals(ORIGINAL, mContent.toString());
        mContent.detach();
    }

    @Test
    public void detachedViewDoesNotReceiveLateResult() {
        AtomicInteger updates = new AtomicInteger();
        mContent.attach(updates::incrementAndGet);
        mContent.performAction();
        mContent.detach();
        int beforeDelivery = updates.get();
        ShadowLooper.idleMainLooper();
        assertEquals(beforeDelivery, updates.get());
        assertEquals(ORIGINAL, mContent.getText());
    }

    @Test
    public void recreatedViewRejectsPreviousViewRequest() {
        mContent.attach(() -> {});
        mContent.performAction();
        mContent.detach();
        mContent.attach(() -> {});
        ShadowLooper.idleMainLooper();
        assertEquals(ORIGINAL, mContent.getText());
        assertEquals(TranslationDialogContent.Action.TRANSLATE, mContent.getAction());
        mContent.performAction();
        ShadowLooper.idleMainLooper();
        assertEquals(TRANSLATED, mContent.getText());
        mContent.detach();
    }

    @Test
    public void providerChangeRejectsQueuedResult() {
        mContent.attach(() -> {});
        mContent.performAction();
        mManager.setEngine(TranslationManager.ENGINE_MICROSOFT);
        ShadowLooper.idleMainLooper();
        assertEquals(ORIGINAL, mContent.getText());
        assertEquals(TranslationDialogContent.Action.TRANSLATE, mContent.getAction());
        mContent.detach();
    }

    @Test
    public void disablingTranslationRestoresOriginal() {
        mContent.attach(() -> {});
        mContent.performAction();
        ShadowLooper.idleMainLooper();
        assertEquals(TRANSLATED, mContent.getText());
        mManager.setEnabled(false);
        ShadowLooper.idleMainLooper();
        assertFalse(mContent.canTranslate());
        assertEquals(ORIGINAL, mContent.getText());
        mContent.detach();
    }

    @Test
    public void commentDisplayPreferencePreservesTranslationConfiguration() {
        mContent.attach(() -> {});
        mContent.performAction();
        ShadowLooper.idleMainLooper();
        String configuration = mManager.getConfigurationKey();
        mManager.setCommentOriginalVisible(true);
        ShadowLooper.idleMainLooper();
        assertEquals(configuration, mManager.getConfigurationKey());
        assertEquals(TRANSLATED, mContent.getText());
        mManager.setTargetLanguage("en");
        ShadowLooper.idleMainLooper();
        assertNotEquals(configuration, mManager.getConfigurationKey());
        assertEquals(ORIGINAL, mContent.getText());
        mContent.detach();
    }
}
