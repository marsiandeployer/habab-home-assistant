package ru.habab.home;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceSpectrumTest {
    private double[] tone(double hz) {
        short[] pcm = new short[VoiceSpectrum.SIZE];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) Math.round(16384 * Math.sin(2 * Math.PI * hz * i / VoiceSpectrum.RATE));
        return new VoiceSpectrum().analyse(pcm);
    }
    @Test public void silenceHasFiniteFloor() {
        for (double db : new VoiceSpectrum().analyse(new short[VoiceSpectrum.SIZE])) assertEquals(-90, db, 0);
    }
    @Test public void lowMidAndHighToneGoToCorrectBands() {
        for (int band = 0; band < 3; band++) {
            double[] result = tone(new double[]{156.25, 1000, 5000}[band]);
            assertEquals(-9.03, result[VoiceSpectrum.BINS + band], 0.1);
            for (int other = 0; other < 3; other++) if (band != other)
                assertTrue(result[VoiceSpectrum.BINS + band] - result[VoiceSpectrum.BINS + other] > 35);
        }
    }
    @Test public void fullNegativePcmDoesNotOverflow() {
        short[] pcm = new short[VoiceSpectrum.SIZE];
        java.util.Arrays.fill(pcm, Short.MIN_VALUE);
        for (double db : new VoiceSpectrum().analyse(pcm)) assertTrue(Double.isFinite(db));
    }
}
