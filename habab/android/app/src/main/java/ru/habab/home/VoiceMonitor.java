package ru.habab.home;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Opt-in ADB metadata. Uses the existing capture; never opens another microphone. */
final class VoiceMonitor implements AutoCloseable {
    private final File directory;
    private final String session = java.util.UUID.randomUUID().toString();
    private final short[] ring = new short[VoiceSpectrum.SIZE];
    private final VoiceSpectrum spectrum = new VoiceSpectrum();
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), runnable -> {
                Thread t = new Thread(runnable, "habab-voice-monitor"); t.setDaemon(true); return t;
            }, new ThreadPoolExecutor.DiscardPolicy());
    private int offset, filled;
    private long checkedAt, publishedAt, sequence, wakeAt;
    private boolean enabled;
    private double wakeScore = Double.NaN;
    private volatile String finishTrigger;

    VoiceMonitor(File directory) { this.directory = directory; }
    void finishReason(String value) { finishTrigger = value; }
    void wake(double score) { wakeAt = System.currentTimeMillis(); wakeScore = score; }

    void accept(short[] pcm, int count, long now, long wakeCount, String phase, int silenced,
            double score, long scoreAt, double threshold, String engine) {
        if (directory == null) return;
        if (now - checkedAt >= 1000 || checkedAt == 0) {
            checkedAt = now;
            long modified = new File(directory, "voice-monitor.request").lastModified();
            long age = System.currentTimeMillis() - modified;
            enabled = modified > 0 && age >= -2000 && age < 15000;
            if (!enabled) { filled = 0; offset = 0; }
        }
        if (!enabled) return;
        for (int i = 0; i < count; i++) {
            ring[offset] = pcm[i]; offset = (offset + 1) % ring.length;
            if (filled < ring.length) filled++;
        }
        if (filled < ring.length || now - publishedAt < 125) return;
        publishedAt = now;
        short[] frame = new short[ring.length];
        for (int i = 0; i < frame.length; i++) frame[i] = ring[(offset + i) % ring.length];
        long at = System.currentTimeMillis(), seq = ++sequence, wake = wakeAt;
        double accepted = wakeScore;
        String endedBy = finishTrigger;
        writer.execute(() -> {
            try {
                double[] powers = spectrum.analyse(frame);
                double energy = 0; int peak = 0;
                for (short sample : frame) { energy += (double) sample * sample; peak = Math.max(peak, Math.abs((int) sample)); }
                JSONArray bins = new JSONArray();
                for (int i = 0; i < VoiceSpectrum.BINS; i++) bins.put(powers[i]);
                JSONObject row = new JSONObject().put("schema", 1).put("session", session)
                        .put("sequence", seq).put("at_ms", at).put("sample_rate", VoiceSpectrum.RATE)
                        .put("bins_db", bins).put("low_db", powers[VoiceSpectrum.BINS])
                        .put("mid_db", powers[VoiceSpectrum.BINS + 1]).put("high_db", powers[VoiceSpectrum.BINS + 2])
                        .put("rms_pcm", Math.sqrt(energy / frame.length)).put("peak_pcm", peak)
                        .put("rms_db", VoiceSpectrum.db(energy / frame.length / (32768.0 * 32768.0)))
                        .put("peak_db", VoiceSpectrum.db(peak * (double) peak / (32768.0 * 32768.0)))
                        .put("wake_count", wakeCount).put("wake_at_ms", wake)
                        .put("phase", phase).put("silenced", silenced);
                if (endedBy != null) row.put("finish_trigger", endedBy);
                row.put("wake_engine", engine).put("threshold", threshold)
                        .put("score_at_ms", scoreAt);
                if (Double.isFinite(score)) row.put("model_score", score);
                if (Double.isFinite(accepted)) row.put("wake_score", accepted);
                VoiceStatusFile.write(new File(directory, "voice-monitor.json").toPath(),
                        row.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) { /* Diagnostics cannot interrupt capture. */ }
            finally { java.util.Arrays.fill(frame, (short) 0); }
        });
    }
    public void close() { writer.shutdownNow(); java.util.Arrays.fill(ring, (short) 0); }
}
