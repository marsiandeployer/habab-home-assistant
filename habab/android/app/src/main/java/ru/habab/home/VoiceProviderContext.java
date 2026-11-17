package ru.habab.home;

import org.json.JSONArray;
import org.json.JSONObject;

/** Public provider identity only: no keys, model responses or connection titles. */
final class VoiceProviderContext {
    static String normalize(String provider) {
        return "gemini".equals(provider) || "openai".equals(provider) || "habab".equals(provider) ? provider : "";
    }
    static String selected(JSONObject result) {
        JSONArray entries = result.optJSONArray("connections");
        if (entries == null) return "";
        String selected = "";
        int matches = 0;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && entry.optBoolean("assistant_selected", false)) {
                selected = normalize(entry.optString("provider")); matches++;
            }
        }
        return matches == 1 ? selected : "";
    }
}
