package ru.habab.home;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Bundled Russian PCM prompts, independent of network and installed TTS voices. */
final class VoiceErrorPrompt {
    static final int MAX_SAMPLES = VoiceCuePcm.RATE * 12;
    private VoiceErrorPrompt() {}

    static String resourceName(String code) {
        if (code == null) return "voice_error_connection";
        switch (code) {
            case "busy": return "voice_error_busy";
            case "runtime_error": case "runtime_start_failed": case "runtime_timeout":
            case "not_installed": case "binary_changed": case "not_found": case "model_error":
                return "voice_error_runtime";
            case "provider_not_ready": return "voice_error_settings";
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

    static String providerResource(String provider, String code) {
        if (code == null || code.equals("busy") || code.startsWith("runtime_") || code.equals("not_installed")
                || code.equals("binary_changed") || code.equals("not_found") || code.equals("model_error") || code.equals("voice_authorization_required") || code.equals("voice_authorization_expired")
                || code.equals("voice_authorization_not_saved") || code.equals("invalid_voice_authorization")
                || code.equals("microphone_unavailable") || code.equals("microphone_read_failed")
                || code.equals("microphone_permission_revoked") || code.equals("voice_audio_busy")
                || code.equals("voice_audio_interrupted") || code.equals("voice_signal_unavailable")
                || code.equals("voice_playback_failed") || code.equals("voice_playback_unavailable")) return null;
        if ("gemini".equals(provider)) return "voice_provider_gemini";
        if ("openai".equals(provider)) return "voice_provider_openai";
        if ("habab".equals(provider)) return "voice_provider_habab";
        return null;
    }

    static short[] combine(short[] prefix, short[] body) {
        if (prefix == null) return body;
        int gap = VoiceCuePcm.RATE / 10;
        short[] combined = java.util.Arrays.copyOf(prefix, prefix.length + gap + body.length);
        System.arraycopy(body, 0, combined, prefix.length + gap, body.length);
        return combined;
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
