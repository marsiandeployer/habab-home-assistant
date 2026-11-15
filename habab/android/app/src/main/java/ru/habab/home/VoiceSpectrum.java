package ru.habab.home;

/** Hann-windowed, one-sided FFT power, relative to full-scale PCM16. No audio retained. */
final class VoiceSpectrum {
    static final int SIZE = 1024;
    static final int RATE = 16000;
    static final int BINS = 24;
    private final double[] real = new double[SIZE], imaginary = new double[SIZE];
    static double db(double power) { return Math.max(-90, 10 * Math.log10(Math.max(1e-9, power))); }

    double[] analyse(short[] pcm) {
        double windowEnergy = 0;
        for (int i = 0; i < SIZE; i++) {
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SIZE - 1));
            real[i] = pcm[i] / 32768.0 * w;
            imaginary[i] = 0;
            windowEnergy += w * w;
        }
        for (int i = 1, j = 0; i < SIZE; i++) {
            int bit = SIZE >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { double t = real[i]; real[i] = real[j]; real[j] = t; }
        }
        for (int length = 2; length <= SIZE; length <<= 1) {
            double angle = -2 * Math.PI / length;
            for (int start = 0; start < SIZE; start += length) {
                for (int j = 0; j < length / 2; j++) {
                    int a = start + j, b = a + length / 2;
                    double c = Math.cos(angle * j), s = Math.sin(angle * j);
                    double r = real[b] * c - imaginary[b] * s;
                    double im = real[b] * s + imaginary[b] * c;
                    real[b] = real[a] - r; imaginary[b] = imaginary[a] - im;
                    real[a] += r; imaginary[a] += im;
                }
            }
        }
        double[] result = new double[BINS + 3];
        for (int k = 1; k <= SIZE / 2; k++) {
            double hz = k * RATE / (double) SIZE;
            double power = (real[k] * real[k] + imaginary[k] * imaginary[k])
                    * (k == SIZE / 2 ? 1 : 2) / (SIZE * windowEnergy);
            if (hz < 80) continue;
            int bin = Math.min(BINS - 1, (int) (Math.log(hz / 80) / Math.log(100) * BINS));
            result[bin] += power;
            result[BINS + (hz < 300 ? 0 : hz < 3000 ? 1 : 2)] += power;
        }
        for (int i = 0; i < result.length; i++) result[i] = db(result[i]);
        return result;
    }
}
