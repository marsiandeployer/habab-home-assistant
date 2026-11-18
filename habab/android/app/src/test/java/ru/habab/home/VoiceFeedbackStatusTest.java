package ru.habab.home;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceFeedbackStatusTest {
    private final String owner = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    @Test public void filtersOtherOwnersAndNeverExportsPrivateTextOrToken() throws Exception {
        JSONObject row = new JSONObject().put("owner_id", owner).put("state", "saved_locally")
                .put("feedback", "private feedback").put("context", "private context")
                .put("delivery_status", "rejected").put("delivery_error", "credential_invalid")
                .put("created_at", "2026-11-18T18:00:00Z");
        JSONObject other = new JSONObject(row.toString()).put("owner_id", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        JSONObject data = new JSONObject().put("records", new JSONObject().put("one", row).put("two", other))
                .put("feedback_delivery", new JSONObject().put("enabled", true).put("token", "private-token"));
        JSONObject result = VoiceFeedbackStatus.project(new JSONObject().put("data", data), owner);
        assertEquals(1, result.getInt("local_count")); assertEquals(0, result.getInt("server_received_count"));
        assertTrue(result.toString().contains("credential_invalid"));
        for (String secret : new String[]{"private feedback", "private context", "private-token", owner, "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}) assertFalse(result.toString().contains(secret));
    }
    @Test(expected=IllegalArgumentException.class) public void requiresAuthenticatedOwner() throws Exception {
        VoiceFeedbackStatus.project(new JSONObject().put("data", new JSONObject()), "");
    }
}
