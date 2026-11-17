package ru.habab.home;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Bundled Russian PCM prompts, independent of network and installed TTS voices. */
final class VoiceErrorPrompt {
    static final int MAX_SAMPLES = VoiceCuePcm.RATE * 6;
    private VoiceErrorPrompt() {}

    static String resourceName(String code) {
        if (code == null) return "voice_error_connection";
        switch (code) {
            case "voice_authorization_required": case "voice_authorization_expired":
            case "voice_authorization_not_saved": case "invalid_voice_authorization":
                return "voice_error_authorization";
            case "realtime_provider_rejected": return "voice_error_key";
            case "voice_rate_limited": return "voice_error_limit";
            case "voice_timeout": case "voice_connection_too_slow": case "voice_playback_timeout":
                return "voice_error_timeout";
            case "realtime_unavailable": case "habab_voice_not_ready": case "realtime_provider_error":
                return "voice_error_service";
            case "openai_required": case "provider_required": case "realtime_provider_required":
            case "invalid_voice_settings": return "voice_error_settings";
            case "microphone_permission_revoked": case "microphone_unavailable": case "microphone_read_failed":
                return "voice_error_microphone";
            case "voice_audio_busy": case "voice_audio_interrupted": case "voice_signal_unavailable":
            case "voice_playback_failed": case "voice_playback_unavailable": case "voice_duplicate_route_unavailable":
                return "voice_error_audio";
            case "voice_assistant_failed": case "empty_assistant_reply": case "realtime_response_failed":
                return "voice_error_assistant";
            default: return "voice_error_connection";
        }
    }

    static short[] read(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (bytes.size() + count > MAX_SAMPLES * 2) throw new IOException("prompt_too_large");
            bytes.write(buffer, 0, count);
        }
        byte[] pcm = bytes.toByteArray();
        if (pcm.length == 0 || pcm.length % 2 != 0) throw new IOException("invalid_prompt_pcm");
        short[] samples = new short[pcm.length / 2];
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        return samples;
    }
}
