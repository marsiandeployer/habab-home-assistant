package ru.habab.home;

import java.util.function.IntFunction;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceActivityTextTest {
    private final IntFunction<String> copy = id -> id == R.string.voice_activity_running ? "RUNNING"
            : id == R.string.voice_activity_completed ? "DONE" : id == R.string.voice_activity_you ? "YOU"
            : id == R.string.voice_activity_assistant ? "ASSISTANT" : "NOTE";
    @Test public void commandAppearsWhileRunningAndUpdatesWithActualOutput() throws Exception {
        JSONObject event = new JSONObject("{\"session_id\":\"s\",\"working\":true,\"activity\":{\"executor\":\"codex\",\"model\":\"fixture\",\"tools\":[{\"name\":\"bash\",\"status\":\"running\",\"input\":\"read sensor\"}]}}");
        String started = VoiceActivityText.format(event, copy);
        assertTrue(started.contains("codex / fixture"));
        assertTrue(started.contains("read sensor"));
        assertTrue(started.contains("RUNNING"));
        JSONObject tool = event.getJSONObject("activity").getJSONArray("tools").getJSONObject(0);
        tool.put("status", "completed").put("output", "door closed");
        String done = VoiceActivityText.format(event, copy);
        assertTrue(done.contains("DONE")); assertTrue(done.contains("door closed"));
    }
    @Test public void finishPreservesConversationAndStopsShowingRunningExecutor() throws Exception {
        JSONObject prior = new JSONObject("{\"session_id\":\"s\",\"working\":true,\"messages\":[{\"role\":\"user\",\"text\":\"check door\"}],\"activity\":{\"executor\":\"codex\"}}");
        JSONObject observed = VoiceActivityText.merge(null, prior);
        JSONObject persisting = VoiceActivityText.merge(observed, new JSONObject("{\"session_id\":\"s\",\"working\":true,\"activity\":{\"executor\":\"codex\",\"tools\":[]}}"));
        JSONObject done = VoiceActivityText.merge(persisting, new JSONObject("{\"session_id\":\"s\",\"working\":false}"));
        String result = VoiceActivityText.format(done, copy);
        assertTrue(result.contains("check door")); assertFalse(result.contains("RUNNING"));
        assertFalse(VoiceActivityText.format(VoiceActivityText.merge(prior,
                new JSONObject("{\"session_id\":\"other\",\"working\":false}")), copy).contains("check door"));
    }
    @Test public void ignoresNonConversationRolesAndNeverInterpretsMarkup() throws Exception {
        JSONObject event = new JSONObject("{\"messages\":[{\"role\":\"reasoning\",\"text\":\"private reasoning\"},{\"role\":\"assistant\",\"text\":\"<script>actual plain text</script>\"}]}");
        String result = VoiceActivityText.format(event, copy);
        assertFalse(result.contains("private reasoning"));
        assertTrue(result.contains("<script>actual plain text</script>"));
    }
    @Test public void endingTaskRetainsObservedCommandWithoutClaimingItCompleted() throws Exception {
        JSONObject prior = new JSONObject("{\"session_id\":\"s\",\"working\":true,\"activity\":{\"executor\":\"codex\",\"tools\":[{\"name\":\"bash\",\"status\":\"running\",\"input\":\"check door\"}]}}");
        JSONObject observed = VoiceActivityText.merge(null, prior);
        JSONObject persisting = VoiceActivityText.merge(observed, new JSONObject("{\"session_id\":\"s\",\"working\":true,\"activity\":{\"executor\":\"codex\",\"tools\":[]}}"));
        JSONObject done = VoiceActivityText.merge(persisting, new JSONObject("{\"session_id\":\"s\",\"working\":false}"));
        String text = VoiceActivityText.format(done, copy);
        assertTrue(text.contains("check door")); assertFalse(text.contains("DONE"));
        assertFalse(text.contains("RUNNING"));
        JSONObject next = VoiceActivityText.merge(done, new JSONObject("{\"session_id\":\"s\",\"working\":true}"));
        assertFalse(VoiceActivityText.format(next, copy).contains("check door"));
    }
}
