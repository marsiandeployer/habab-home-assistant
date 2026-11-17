package ru.habab.home;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceProviderContextTest {
    @Test public void onlyTheSelectedWhitelistedProviderMayBeSpoken() throws Exception {
        assertEquals("habab", VoiceProviderContext.selected(new JSONObject("{connections:[{provider:gemini,assistant_selected:false},{provider:habab,assistant_selected:true}]}")));
        assertEquals("", VoiceProviderContext.selected(new JSONObject("{connections:[{provider:unknown,assistant_selected:true}]}")));
        assertEquals("", VoiceProviderContext.selected(new JSONObject("{connections:[{provider:gemini,assistant_selected:true},{provider:openai,assistant_selected:true}]}")));
        assertEquals("", VoiceProviderContext.selected(new JSONObject()));
    }
    @Test public void localHardwareErrorsDoNotBlameTheCloudProvider() {
        assertNull(VoiceErrorPrompt.providerResource("gemini", "microphone_unavailable"));
        assertNull(VoiceErrorPrompt.providerResource("gemini", "runtime_error"));
        assertEquals("runtime_error", VoiceFailure.fromHttp(400, "runtime_error").getMessage());
        assertEquals(400, VoiceFailure.fromHttp(400, "runtime_error").httpStatus);
        assertEquals("voice_error_runtime", VoiceErrorPrompt.resourceName("runtime_error"));
        assertNull(VoiceErrorPrompt.providerResource("gemini", "voice_authorization_expired"));
        assertNull(VoiceErrorPrompt.providerResource("arbitrary service", "realtime_unavailable"));
        assertEquals("voice_provider_openai", VoiceErrorPrompt.providerResource("openai", "realtime_provider_rejected"));
    }
}
