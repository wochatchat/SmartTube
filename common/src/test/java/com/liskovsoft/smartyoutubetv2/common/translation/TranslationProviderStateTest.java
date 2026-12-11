package com.liskovsoft.smartyoutubetv2.common.translation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TranslationProviderStateTest {
    @Test
    public void rateLimitHonorsServerDelayAndAllowsOneRecoveryProbe() {
        TranslationProviderState state = new TranslationProviderState();
        long request = state.tryAcquire(1_000L);
        state.recordResult(request, false, 80L, 60_000L, 1_080L);

        assertEquals(60_000L, state.retryAfterMs(1_080L));
        assertEquals(-1L, state.tryAcquire(30_000L));
        long probe = state.tryAcquire(61_080L);
        assertTrue(probe >= 0L);
        assertEquals(-1L, state.tryAcquire(61_080L));

        state.recordResult(probe, true, 120L, 0L, 61_200L);
        assertEquals(0L, state.retryAfterMs(61_200L));
        assertTrue(state.tryAcquire(61_200L) >= 0L);
    }

    @Test
    public void cooldownGrowsAndCapsAfterRepeatedFailures() {
        TranslationProviderState state = new TranslationProviderState();
        long now = 10_000L;
        for (int i = 0; i < 7; i++) {
            long generation = state.tryAcquire(now);
            assertTrue(generation >= 0L);
            state.recordResult(generation, false, 10L, 0L, now);
            long cooldown = state.retryAfterMs(now);
            assertTrue(cooldown <= 300_000L);
            now += cooldown;
            assertEquals(0L, state.retryAfterMs(now));
        }
        long probe = state.tryAcquire(now);
        state.recordResult(probe, false, 10L, 0L, now);
        assertEquals(300_000L, state.retryAfterMs(now));
    }

    @Test
    public void staleSuccessCannotClearCooldownFromConcurrentFailure() {
        TranslationProviderState state = new TranslationProviderState();
        long oldRequest = state.tryAcquire(0L);
        long concurrentRequest = state.tryAcquire(0L);
        state.recordResult(oldRequest, false, 50L, 0L, 50L);
        state.recordResult(concurrentRequest, true, 100L, 0L, 100L);

        assertEquals(4_950L, state.retryAfterMs(100L));
        assertEquals(-1L, state.tryAcquire(100L));
    }

    @Test
    public void lateServerDelayInvalidatesAnEarlierRecoveryProbe() {
        TranslationProviderState state = new TranslationProviderState();
        long firstRequest = state.tryAcquire(0L);
        long delayedRequest = state.tryAcquire(0L);
        state.recordResult(firstRequest, false, 100L, 0L, 100L);
        long probe = state.tryAcquire(5_100L);
        assertTrue(probe >= 0L);

        state.recordResult(delayedRequest, false, 5_200L, 60_000L, 5_200L);
        state.recordResult(probe, true, 200L, 0L, 5_300L);
        assertEquals(59_900L, state.retryAfterMs(5_300L));
        assertEquals(-1L, state.tryAcquire(5_300L));

        long nextProbe = state.tryAcquire(65_200L);
        assertTrue(nextProbe >= 0L);
        assertEquals(-1L, state.tryAcquire(65_200L));
        state.recordResult(nextProbe, true, 100L, 0L, 65_300L);
        assertEquals(0L, state.retryAfterMs(65_300L));
        assertTrue(state.tryAcquire(65_300L) >= 0L);
    }

    @Test
    public void statisticsAndCooldownAreIsolatedPerProvider() {
        TranslationProviderState limited = new TranslationProviderState();
        TranslationProviderState healthy = new TranslationProviderState();
        limited.recordResult(limited.tryAcquire(0L), false, 100L, 60_000L, 100L);
        limited.recordFallbacks(1);

        assertEquals(-1L, limited.tryAcquire(100L));
        assertTrue(healthy.tryAcquire(100L) >= 0L);
        assertEquals(0L, healthy.snapshot(100L).requests);
        assertEquals(0L, healthy.snapshot(100L).fallbacks);
        assertEquals(0L, healthy.retryAfterMs(100L));
    }

    @Test
    public void cacheAndFallbackStatisticsContainOnlyAggregates() {
        TranslationProviderState state = new TranslationProviderState();
        state.recordText(true, 3L);
        state.recordText(false, 1L);
        state.recordFallbacks(2);
        long generation = state.tryAcquire(100L);
        state.recordResult(generation, true, 90L, 0L, 190L);

        TranslationManager.Statistics statistics = state.snapshot(190L);
        assertEquals(1L, statistics.requests);
        assertEquals(1L, statistics.successes);
        assertEquals(90L, statistics.averageResponseMs);
        assertEquals(75, statistics.cacheHitPercent);
        assertEquals(2L, statistics.fallbacks);
        assertEquals(0L, statistics.cooldownMs);
    }

    @Test
    public void clearingStatisticsLeavesProviderCooldownIntact() {
        TranslationProviderState state = new TranslationProviderState();
        long generation = state.tryAcquire(100L);
        state.recordResult(generation, false, 10L, 0L, 110L);
        long cooldown = state.retryAfterMs(110L);
        state.clearStatistics();

        TranslationManager.Statistics statistics = state.snapshot(110L);
        assertEquals(0L, statistics.requests);
        assertEquals(0L, statistics.fallbacks);
        assertEquals(cooldown, statistics.cooldownMs);
        assertEquals(-1L, state.tryAcquire(110L));
    }
}
