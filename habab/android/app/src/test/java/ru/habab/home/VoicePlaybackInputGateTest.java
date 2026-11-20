package ru.habab.home;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoicePlaybackInputGateTest {
    private static final int FRAME = VoicePlaybackInputGate.SAMPLE_RATE / 50;

    private static short[] samples(int amplitude) {
        short[] result = new short[FRAME];
        Arrays.fill(result, (short) amplitude);
        return result;
    }

    @Test public void softEchoIsSilencedAcrossPlaybackGapsAndTail() {
        VoicePlaybackInputGate gate = new VoicePlaybackInputGate();
        short[] echo = samples(800);
        assertArrayEquals(new short[FRAME], gate.capture(echo, FRAME, true, 1000).samples);
        assertArrayEquals(new short[FRAME], gate.capture(echo, FRAME, true, 1200).samples);
        gate.playbackEnded(1210);
        assertEquals(349, gate.sincePlaybackEnded(1559));
        assertArrayEquals(new short[FRAME], gate.capture(echo, FRAME, false, 1559).samples);
        assertSame(echo, gate.capture(echo, FRAME, false, 1560).samples);
    }

    @Test public void singleLoudFrameDoesNotInterruptOrLeakIntoProviderAudio() {
        VoicePlaybackInputGate gate = new VoicePlaybackInputGate();
        assertNull(gate.capture(samples(2400), FRAME, true, 1000));
        VoicePlaybackInputGate.Input input = gate.capture(samples(600), FRAME, true, 1020);
        assertFalse(input.interrupt);
        assertEquals(2 * FRAME, input.count);
        assertArrayEquals(new short[2 * FRAME], input.samples);
    }

    @Test public void sustainedSpeechInterruptsAndKeepsItsFirstFrameExactlyOnce() {
        VoicePlaybackInputGate gate = new VoicePlaybackInputGate();
        gate.playbackEnded(990);
        int frames = VoicePlaybackInputGate.CONFIRM_SAMPLES / FRAME;
        short[] expected = new short[frames * FRAME];
        VoicePlaybackInputGate.Input input = null;
        for (int i = 0; i < frames; i++) {
            short[] frame = samples(1900 + i);
            System.arraycopy(frame, 0, expected, i * FRAME, FRAME);
            input = gate.capture(frame, FRAME, false, 1000 + i * 20);
            Arrays.fill(frame, (short) 0); // The microphone reuses capture arrays.
            if (i + 1 < frames) assertNull(input);
        }
        assertNotNull(input);
        assertTrue(input.interrupt);
        assertEquals(expected.length, input.count);
        // Only the earlier frames require copies. The interrupted batch is owned by the gate.
        assertArrayEquals(expected, input.samples);
        short[] next = samples(700);
        assertSame(next, gate.capture(next, FRAME, false, 1150).samples);
    }

    @Test public void userStartingBeforeTailExpiresKeepsTheBufferedOnset() {
        VoicePlaybackInputGate gate = new VoicePlaybackInputGate();
        gate.playbackEnded(1000);
        assertNull(gate.capture(samples(2200), FRAME, false, 1340));
        VoicePlaybackInputGate.Input input = gate.capture(samples(2100), FRAME, false, 1360);
        assertFalse(input.interrupt);
        assertEquals(2 * FRAME, input.count);
        assertEquals(2200, input.samples[0]);
        assertEquals(2100, input.samples[FRAME]);
    }
}
