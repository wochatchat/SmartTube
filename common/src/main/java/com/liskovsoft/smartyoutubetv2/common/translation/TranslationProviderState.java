package com.liskovsoft.smartyoutubetv2.common.translation;

import java.util.concurrent.TimeUnit;

/** Provider-local counters and a single recovery probe after a failure. No text is retained. */
final class TranslationProviderState {
    private static final long INITIAL_COOLDOWN_MS = 5_000L;
    private static final long MAX_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(5);

    private long mRequests;
    private long mSuccesses;
    private long mElapsedMs;
    private long mTexts;
    private long mCacheHits;
    private long mFallbacks;
    private int mFailures;
    private long mRetryAtMs;
    private boolean mProbeInFlight;
    private long mGeneration;

    synchronized long tryAcquire(long nowMs) {
        if (mFailures == 0) {
            return mGeneration;
        }
        if (nowMs < mRetryAtMs || mProbeInFlight) {
            return -1L;
        }
        mProbeInFlight = true;
        return mGeneration;
    }

    synchronized void recordResult(long generation, boolean success, long elapsedMs,
                                   long retryAfterMs, long nowMs) {
        if (generation < 0L) {
            return;
        }
        mRequests++;
        mElapsedMs += Math.max(0L, elapsedMs);
        if (success) {
            mSuccesses++;
            // A late concurrent success must not undo a newer request's failure.
            if (generation == mGeneration && mProbeInFlight) {
                mFailures = 0;
                mRetryAtMs = 0L;
                mProbeInFlight = false;
                mGeneration++;
            }
            return;
        }
        long serverDelay = Math.min(Math.max(0L, retryAfterMs), TimeUnit.DAYS.toMillis(1));
        if (generation != mGeneration) {
            long serverRetryAt = nowMs + serverDelay;
            if (serverDelay > 0L && serverRetryAt > mRetryAtMs) {
                // A delayed rate-limit response can arrive after a newer recovery probe started.
                mRetryAtMs = serverRetryAt;
                mFailures = Math.max(mFailures, 1);
                mGeneration++;
                mProbeInFlight = false;
            }
            return;
        }
        mGeneration++;
        mProbeInFlight = false;
        mFailures = Math.min(mFailures + 1, 7);
        long backoff = Math.min(INITIAL_COOLDOWN_MS << (mFailures - 1), MAX_COOLDOWN_MS);
        mRetryAtMs = Math.max(mRetryAtMs, nowMs + Math.max(backoff, serverDelay));
    }

    synchronized void recordText(boolean fromCache) {
        recordText(fromCache, 1L);
    }

    synchronized void recordText(boolean fromCache, long count) {
        if (count <= 0L) {
            return;
        }
        mTexts += count;
        if (fromCache) {
            mCacheHits += count;
        }
    }

    synchronized void recordFallbacks(int count) {
        mFallbacks += Math.max(0, count);
    }

    synchronized void clearStatistics() {
        mRequests = 0L;
        mSuccesses = 0L;
        mElapsedMs = 0L;
        mTexts = 0L;
        mCacheHits = 0L;
        mFallbacks = 0L;
    }

    synchronized long retryAfterMs(long nowMs) {
        return Math.max(0L, mRetryAtMs - nowMs);
    }

    synchronized TranslationManager.Statistics snapshot(long nowMs) {
        return new TranslationManager.Statistics(mRequests, mSuccesses,
                mRequests == 0 ? 0L : mElapsedMs / mRequests,
                mTexts == 0 ? 0 : (int) (mCacheHits * 100L / mTexts),
                mFallbacks, retryAfterMs(nowMs));
    }
}
