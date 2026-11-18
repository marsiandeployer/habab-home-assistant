package ru.habab.home;

import java.util.function.IntFunction;
import org.json.JSONArray;
import org.json.JSONObject;

/** Plain, bounded presentation of actual conversation and executor events. No reasoning. */
final class VoiceActivityText {
    static JSONObject merge(JSONObject previous, JSONObject event) {
        JSONObject result = new JSONObject();
        try {
            boolean same = previous != null && previous.optString("session_id").equals(event.optString("session_id"));
            if (same) {
                java.util.Iterator<String> keys = previous.keys();
                while (keys.hasNext()) { String key = keys.next(); result.put(key, previous.get(key)); }
            }
            java.util.Iterator<String> keys = event.keys();
            while (keys.hasNext()) { String key = keys.next(); result.put(key, event.get(key)); }
            if (event.optBoolean("working") && (previous == null || !previous.optBoolean("working")))
                result.remove("last_activity");
            JSONObject observed = result.optJSONObject("activity");
            if (observed != null && observed.optJSONArray("tools") != null
                    && observed.optJSONArray("tools").length() > 0) result.put("last_activity", observed);
            if (event.has("working") && !event.optBoolean("working")) {
                result.remove("activity");
            }
        } catch (org.json.JSONException ignored) { return event; }
        return result;
    }
    private static void tools(StringBuilder out, JSONArray calls, IntFunction<String> copy) {
        tools(out, calls, copy, false);
    }
    private static void tools(StringBuilder out, JSONArray calls, IntFunction<String> copy, boolean historical) {
        if (calls == null) return;
        for (int i = Math.max(0, calls.length() - 4); i < calls.length(); i++) {
            JSONObject call = calls.optJSONObject(i);
            if (call == null) continue;
            String status = call.optString("status");
            int label = "completed".equals(status) ? R.string.voice_activity_completed
                    : "error".equals(status) ? R.string.voice_activity_failed
                    : "running".equals(status) ? (historical ? R.string.voice_activity_last_running
                        : R.string.voice_activity_running) : R.string.voice_activity_pending;
            out.append("\n").append(call.optString("name", "tool")).append(" · ").append(copy.apply(label)).append('\n');
            for (String field : new String[]{"input", "output", "error"}) {
                String value = call.optString(field);
                if (!value.isEmpty()) out.append(value.substring(0, Math.min(value.length(), 4000))).append('\n');
            }
            if (call.optBoolean("truncated")) out.append(copy.apply(R.string.voice_activity_truncated)).append('\n');
        }
    }
    static String format(JSONObject event, IntFunction<String> copy) {
        StringBuilder out = new StringBuilder();
        JSONArray messages = event.optJSONArray("messages");
        if (messages != null) for (int i = Math.max(0, messages.length() - 6); i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if (message == null) continue;
            String role = message.optString("role");
            if (!"user".equals(role) && !"assistant".equals(role)) continue;
            String text = message.optString("text");
            if (!text.isEmpty()) out.append(copy.apply("user".equals(role) ? R.string.voice_activity_you
                    : R.string.voice_activity_assistant)).append("\n")
                    .append(text.substring(0, Math.min(text.length(), 2000))).append("\n\n");
            tools(out, message.optJSONArray("tool_calls"), copy);
        }
        JSONObject activity = event.optJSONObject("activity");
        if (event.optBoolean("working")) {
            String executor = activity == null ? "" : activity.optString("executor");
            String model = activity == null ? "" : activity.optString("model");
            out.append("\n").append(copy.apply(R.string.voice_activity_running));
            if (!executor.isEmpty()) out.append(" · ").append(executor);
            if (!model.isEmpty()) out.append(" / ").append(model);
            out.append('\n');
            if (activity != null) tools(out, activity.optJSONArray("tools"), copy);
        } else {
            JSONObject observed = event.optJSONObject("last_activity");
            if (observed != null && observed.optJSONArray("tools") != null) {
                out.append("\n").append(copy.apply(R.string.voice_activity_last_observation)).append('\n');
                tools(out, observed.optJSONArray("tools"), copy, true);
            }
        }
        String result = out.toString().trim();
        if (result.length() > 24000) result = result.substring(result.length() - 24000) + "\n" + copy.apply(R.string.voice_activity_truncated);
        return result;
    }
    private VoiceActivityText() { }
}
