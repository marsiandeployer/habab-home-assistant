package ru.habab.home;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceErrorPromptTest {
    @Test public void credentialsLimitsAndTransportFailuresStayDistinct() {
        assertEquals("voice_error_authorization", VoiceErrorPrompt.resourceName("voice_authorization_expired"));
        assertEquals("voice_error_key", VoiceErrorPrompt.resourceName("realtime_provider_rejected"));
        assertEquals("voice_error_limit", VoiceErrorPrompt.resourceName("voice_rate_limited"));
        assertEquals("voice_error_service", VoiceErrorPrompt.resourceName("realtime_unavailable"));
        assertEquals("voice_error_connection", VoiceErrorPrompt.resourceName("unknown-provider-body"));
        assertEquals("voice_error_connection", VoiceErrorPrompt.resourceName(null));
    }

    @Test public void pcmIsLittleEndianAndMalformedOrOversizedAudioIsRejected() throws Exception {
        assertArrayEquals(new short[]{1, -32768}, VoiceErrorPrompt.read(new ByteArrayInputStream(new byte[]{1, 0, 0, -128})));
        assertThrows(IOException.class, () -> VoiceErrorPrompt.read(new ByteArrayInputStream(new byte[0])));
        assertThrows(IOException.class, () -> VoiceErrorPrompt.read(new ByteArrayInputStream(new byte[3])));
        assertThrows(IOException.class, () -> VoiceErrorPrompt.read(new ByteArrayInputStream(new byte[VoiceErrorPrompt.MAX_SAMPLES * 2 + 2])));
    }
}
