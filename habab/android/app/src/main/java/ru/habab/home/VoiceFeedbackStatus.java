package ru.habab.home;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only delivery metadata for the authenticated owner. Never returns feedback text or credentials. */
final class VoiceFeedbackStatus {
    static JSONObject project(JSONObject stored, String owner) throws Exception {
        if (owner == null || !owner.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("owner_required");
        JSONObject data = stored.optJSONObject("data");
        if (data == null) throw new IllegalArgumentException("feedback_unavailable");
        JSONObject records = data.optJSONObject("records");
        int count = 0, delivered = 0;
        JSONArray recent = new JSONArray();
        if (records != null) {
            java.util.List<JSONObject> own = new java.util.ArrayList<>();
            java.util.Iterator<String> keys = records.keys();
            while (keys.hasNext()) {
                JSONObject row = records.optJSONObject(keys.next());
                if (row != null && owner.equals(row.optString("owner_id")) && "saved_locally".equals(row.optString("state"))) own.add(row);
            }
            own.sort((a, b) -> b.optString("created_at").compareTo(a.optString("created_at")));
            count = own.size();
            for (JSONObject row : own) {
                if ("saved_on_server".equals(row.optString("delivery_status"))) delivered++;
                if (recent.length() >= 5) continue;
                JSONObject safe = new JSONObject();
                String at = row.optString("created_at");
                if (at.matches("[0-9TZ:+. -]{1,40}")) safe.put("created_at", at);
                for (String field : new String[]{"state", "delivery_status", "delivery_error", "server_issue_state"}) {
                    String value = row.optString(field);
                    if (value.matches("[a-z_]{1,64}")) safe.put(field, value);
                }
                recent.put(safe);
            }
        }
        return new JSONObject().put("local_count", count).put("server_received_count", delivered)
                .put("recent", recent);
    }
    static JSONObject read(File appFiles, String owner) throws Exception {
        File file = new File(appFiles, "config/.storage/habab_home.feedback_receipts");
        if (!file.isFile() || file.length() > 4 * 1024 * 1024) throw new java.io.IOException("feedback_unavailable");
        return project(new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)), owner);
    }
    private VoiceFeedbackStatus() { }
}
