package cl.streambox.tv;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Bounded, process-only opening measurements. The logs carry no channel names, URLs or
 * credentials; the source URL of each attempt only goes to {@link SignalReports} (0.7.04, the
 * TV's daily signal report), which keeps public URLs without tokens.
 */
final class PlaybackStartupMetrics {
    enum Reason { CHANNEL, RETRY, REFRESH, FALLBACK }
    private static final int MAX_HISTORY = 128;
    private final LongSupplier nanoTime;
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    private long sequence;
    private Attempt active;
    private volatile Consumer<Sample> finishedListener;

    PlaybackStartupMetrics() { this(System::nanoTime); }
    PlaybackStartupMetrics(LongSupplier nanoTime) { this.nanoTime = nanoTime; }

    synchronized long begin(String provider, Reason reason) {
        finishCurrent();
        String safeProvider = provider != null && provider.matches("[a-zA-Z0-9_-]{1,32}")
                ? provider.toLowerCase(Locale.ROOT) : "direct";
        active = new Attempt(++sequence, safeProvider, reason, nanoTime.getAsLong());
        return sequence;
    }

    synchronized long currentId() { return active == null ? -1L : active.id; }
    /** Called when an attempt ends (zap, retry, close): feeds the TV signal report. */
    void setFinishedListener(Consumer<Sample> listener) { finishedListener = listener; }
    /** URL the player opened for this attempt (the first one seen is kept). */
    synchronized void source(long id, String url) {
        if (matches(id) && active.sourceUrl == null && url != null) active.sourceUrl = url;
    }
    synchronized void dequeued(long id) { if (matches(id)) active.dequeued = elapsed(); }
    synchronized void resolved(long id) { if (matches(id)) active.resolved = elapsed(); }
    synchronized void stage(long id, ResolutionStage stage) {
        if (!matches(id)) return;
        if (stage == ResolutionStage.CACHE_REUSED) active.cacheReused = true;
    }
    synchronized void manifest(long id) {
        if (matches(id) && active.manifest < 0L) active.manifest = elapsed();
    }
    synchronized void segment(long id) {
        if (matches(id) && active.segment < 0L) active.segment = elapsed();
    }
    synchronized boolean firstFrame(long id) {
        if (!matches(id) || active.firstFrame >= 0L) return false;
        active.firstFrame = elapsed();
        if (active.playingNow && active.playingSince < 0L) active.playingSince = active.firstFrame;
        active.outcome = "playing";
        return true;
    }
    synchronized void buffering(long id, boolean buffering) {
        if (!matches(id) || active.firstFrame < 0L) return;
        if (buffering && active.bufferingSince < 0L) {
            active.bufferingSince = elapsed();
            active.rebuffers++;
        } else if (!buffering && active.bufferingSince >= 0L) {
            active.rebufferMs += elapsed() - active.bufferingSince;
            active.bufferingSince = -1L;
        }
    }
    synchronized void playing(long id, boolean isPlaying) {
        if (!matches(id)) return;
        active.playingNow = isPlaying;
        if (active.firstFrame < 0L) return;
        if (isPlaying && active.playingSince < 0L) {
            active.playingSince = elapsed();
        } else if (!isPlaying && active.playingSince >= 0L) {
            active.playedMs += elapsed() - active.playingSince;
            active.playingSince = -1L;
        }
    }
    synchronized void failed(long id) { if (matches(id)) active.outcome = "failed"; }
    synchronized Sample snapshot() { return active == null ? null : sample(); }
    synchronized void finish() { finishCurrent(); active = null; }
    synchronized List<Sample> samples() {
        List<Sample> result = new ArrayList<>(history);
        if (active != null) result.add(sample());
        return Collections.unmodifiableList(result);
    }

    synchronized String summary(String provider) {
        List<Long> openings = new ArrayList<>();
        int failures = 0;
        int cancelled = 0;
        for (Sample sample : samples()) {
            if (!sample.provider.equals(provider)) continue;
            if (sample.firstFrameMs >= 0) openings.add(sample.firstFrameMs);
            if ("failed".equals(sample.outcome)) failures++;
            if ("cancelled".equals(sample.outcome)) cancelled++;
        }
        Collections.sort(openings);
        return "provider=" + provider + " opened=" + openings.size() + " failed=" + failures
                + " cancelled=" + cancelled + " p50Ms=" + percentile(openings, .50)
                + " p95Ms=" + percentile(openings, .95);
    }

    private static long percentile(List<Long> values, double percentile) {
        return values.isEmpty() ? -1L : values.get(Math.max(0,
                (int) Math.ceil(values.size() * percentile) - 1));
    }
    private boolean matches(long id) { return active != null && active.id == id; }
    private long elapsed() { return Math.max(0L, (nanoTime.getAsLong() - active.started) / 1_000_000L); }
    private Sample sample() {
        long buffer = active.rebufferMs + (active.bufferingSince < 0 ? 0 : elapsed() - active.bufferingSince);
        long played = active.playedMs + (active.playingSince < 0 ? 0 : elapsed() - active.playingSince);
        return new Sample(active, buffer, played);
    }
    private void finishCurrent() {
        if (active == null) return;
        if ("opening".equals(active.outcome)) active.outcome = "cancelled";
        Sample finished = sample();
        history.addLast(finished);
        while (history.size() > MAX_HISTORY) history.removeFirst();
        Consumer<Sample> listener = finishedListener;
        if (listener != null) {
            try {
                listener.accept(finished);
            } catch (RuntimeException ignored) {
                // The report is best effort: it never breaks playback.
            }
        }
    }

    static final class Sample {
        final long id, queueMs, resolvedMs, manifestMs, segmentMs, firstFrameMs, rebufferMs, playedMs;
        final String provider, outcome, sourceUrl;
        final Reason reason;
        final boolean cacheReused;
        final int rebuffers;
        Sample(Attempt value, long rebufferMs, long playedMs) {
            id = value.id; provider = value.provider; reason = value.reason; outcome = value.outcome;
            sourceUrl = value.sourceUrl;
            queueMs = value.dequeued; resolvedMs = value.resolved; manifestMs = value.manifest;
            segmentMs = value.segment; firstFrameMs = value.firstFrame;
            cacheReused = value.cacheReused; rebuffers = value.rebuffers; this.rebufferMs = rebufferMs;
            this.playedMs = playedMs;
        }
        String safeSummary() {
            return "attempt=" + id + " provider=" + provider + " reason=" + reason
                    + " outcome=" + outcome + " queueMs=" + queueMs + " resolvedMs=" + resolvedMs
                    + " manifestMs=" + manifestMs + " segmentMs=" + segmentMs + " firstFrameMs="
                    + firstFrameMs + " cache=" + cacheReused + " rebuffers=" + rebuffers
                    + " rebufferMs=" + rebufferMs + " playedMs=" + playedMs;
        }
    }
    private static final class Attempt {
        final long id, started;
        final String provider;
        final Reason reason;
        long dequeued = -1, resolved = -1, manifest = -1, segment = -1, firstFrame = -1;
        long bufferingSince = -1, rebufferMs;
        long playingSince = -1, playedMs;
        int rebuffers;
        boolean cacheReused;
        boolean playingNow;
        String outcome = "opening";
        String sourceUrl;
        Attempt(long id, String provider, Reason reason, long started) {
            this.id = id; this.provider = provider; this.reason = reason; this.started = started;
        }
    }
}
