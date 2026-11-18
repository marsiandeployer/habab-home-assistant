package ru.habab.home;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceMonitorTest {
    private short[] tone() {
        short[] pcm = new short[VoiceSpectrum.SIZE];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (16384 * Math.sin(2 * Math.PI * 1000 * i / 16000));
        return pcm;
    }
    @Test public void writesNothingWithoutRequest() throws Exception {
        Path directory = Files.createTempDirectory("voice-monitor-off");
        try (VoiceMonitor monitor = new VoiceMonitor(directory.toFile())) {
            monitor.accept(tone(), VoiceSpectrum.SIZE, 2000, 3, "wake", 0, .1, System.currentTimeMillis(), .724, "livekit");
            assertFalse(Files.exists(directory.resolve("voice-monitor.json")));
        } finally { Files.delete(directory); }
    }
    @Test public void publishesActualPcmAndModelValues() throws Exception {
        Path directory = Files.createTempDirectory("voice-monitor-on");
        Path request = directory.resolve("voice-monitor.request"), output = directory.resolve("voice-monitor.json");
        Files.createFile(request);
        try (VoiceMonitor monitor = new VoiceMonitor(directory.toFile())) {
            monitor.wake(.812);
            monitor.finishReason(VoiceFinishTrigger.AUDIO_LIMIT);
            monitor.accept(tone(), VoiceSpectrum.SIZE, 2000, 3, "wake", 0, .123, System.currentTimeMillis(), .724, "livekit");
            long until = System.nanoTime() + 2_000_000_000L;
            while (!Files.exists(output) && System.nanoTime() < until) Thread.sleep(5);
            JSONObject row = new JSONObject(new String(Files.readAllBytes(output), java.nio.charset.StandardCharsets.UTF_8));
            assertEquals(11585, row.getDouble("rms_pcm"), 2);
            assertEquals(16384, row.getInt("peak_pcm"));
            assertEquals(.123, row.getDouble("model_score"), .000001);
            assertEquals(.724, row.getDouble("threshold"), .000001);
            assertEquals(.812, row.getDouble("wake_score"), .000001);
            assertTrue(row.getLong("wake_at_ms") > 0);
            assertEquals(3, row.getInt("wake_count"));
            assertEquals(VoiceFinishTrigger.AUDIO_LIMIT, row.getString("finish_trigger"));
        } finally {
            Files.deleteIfExists(output); Files.deleteIfExists(request); Files.delete(directory);
        }
    }
}
