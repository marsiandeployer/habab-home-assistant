package ru.habab.home;

/** Shields provider input from speaker playback while retaining the beginning of a local interruption. */
final class VoicePlaybackInputGate {
    static final int SAMPLE_RATE = 16000;
    static final int CONFIRM_SAMPLES = SAMPLE_RATE * 120 / 1000;
    static final int ECHO_TAIL_MS = 350;
    // Golova uses RMS 0.04 during playback. Use native PCM16 units here.
    private static final double INTERRUPT_RMS = 0.04 * 32768;
    private final short[] candidate = new short[CONFIRM_SAMPLES];
    private int buffered;
    private long playbackEndedAt = -1;
    private long protectUntil = -1;

    static final class Input {
        final short[] samples;
        final int count;
        final boolean interrupt;
        final int rms;

        Input(short[] samples, int count, boolean interrupt, int rms) {
            this.samples = samples;
            this.count = count;
            this.interrupt = interrupt;
            this.rms = rms;
        }
    }

    void playbackEnded(long now) {
        playbackEndedAt = now;
        protectUntil = now + ECHO_TAIL_MS;
    }

    long sincePlaybackEnded(long now) {
        return playbackEndedAt < 0 ? -1 : now - playbackEndedAt;
    }

    boolean protects(boolean playbackPending, long now) {
        return playbackPending || now < protectUntil;
    }

    /** Returns null while confirming speech. The next batch accounts for all held samples exactly once. */
    Input capture(short[] samples, int count, boolean playbackPending, long now) {
        boolean protectedInput = protects(playbackPending, now);
        if (!protectedInput && buffered == 0) return new Input(samples, count, false, 0);

        double power = 0;
        for (int i = 0; i < count; i++) power += (double) samples[i] * samples[i];
        double rms = Math.sqrt(power / Math.max(1, count));
        boolean strong = rms >= INTERRUPT_RMS;
        int total = buffered + count;
        if (protectedInput && strong && total < CONFIRM_SAMPLES) {
            System.arraycopy(samples, 0, candidate, buffered, count);
            buffered = total;
            return null;
        }

        boolean interrupt = protectedInput && strong;
        short[] output = new short[total];
        if (strong) System.arraycopy(candidate, 0, output, 0, buffered);
        if (!protectedInput || interrupt) System.arraycopy(samples, 0, output, buffered, count);
        java.util.Arrays.fill(candidate, 0, buffered, (short) 0);
        buffered = 0;
        if (interrupt) protectUntil = -1;
        return new Input(output, total, interrupt, (int) Math.round(rms));
    }
}
