package ru.habab.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** Existing capture graph plus owner-authenticated conversation activity. Never starts recording. */
final class VoiceMonitorDialog implements AutoCloseable {
    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ExecutorService activityReader = Executors.newSingleThreadExecutor();
    private final AtomicBoolean pending = new AtomicBoolean();
    private final TextView status, levels, frequencies, score, log, journalState, localError, completion, feedback;
    private final WakeScoreChart chart;
    private final ScrollView logScroll;
    private final File directory;
    private final VoiceCredentials credentials;
    private final LinearLayout content;
    private final boolean embedded;
    private AlertDialog dialog;
    private volatile boolean closed;
    private long heartbeat, wakeCount = -1, lastErrorAt;
    private final long openedAt = System.currentTimeMillis();
    private boolean awakened;
    private JSONObject latestActivity;
    private String lastLog = "";
    private String finishTrigger = "";
    private final VoiceConversationState conversation = new VoiceConversationState();
    private final Runnable connect = this::connectActivity;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed) return;
            if (pending.compareAndSet(false, true)) reader.execute(() -> {
                JSONObject row = null, failure = null;
                try {
                    if (directory != null) {
                        long now = System.currentTimeMillis();
                        if (now - heartbeat >= 1000) {
                            File request = new File(directory, "voice-monitor.request");
                            if (!request.exists()) request.createNewFile();
                            if (!request.setLastModified(now)) throw new java.io.IOException("heartbeat");
                            heartbeat = now;
                        }
                        File file = new File(directory, "voice-monitor.json");
                        if (file.isFile() && file.length() <= 16384) {
                            JSONObject candidate = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                            long age = now - candidate.getLong("at_ms");
                            if (candidate.optInt("schema") == 1 && age >= -2000 && age < 2000) row = candidate;
                        }
                        File errorFile = new File(directory, "voice-last-error.json");
                        if (errorFile.isFile() && errorFile.length() <= 16384) {
                            JSONObject candidate = new JSONObject(new String(Files.readAllBytes(errorFile.toPath()), StandardCharsets.UTF_8));
                            if (candidate.optLong("at") >= openedAt - 2000 && !"ok".equals(candidate.optString("code"))) failure = candidate;
                        }
                    }
                } catch (Exception ignored) { /* Missing samples are shown explicitly. */ }
                JSONObject snapshot = row, errorSnapshot = failure;
                handler.post(() -> {
                    pending.set(false);
                    if (!closed) { render(snapshot); renderError(errorSnapshot); }
                });
            });
            handler.postDelayed(this, 250);
        }
    };

    VoiceMonitorDialog(Activity activity) {
        this(activity, false);
    }
    VoiceMonitorDialog(Activity activity, boolean embedded) {
        this.activity = activity;
        this.embedded = embedded;
        directory = activity.getExternalFilesDir(null);
        credentials = new VoiceCredentials(activity);
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(0xff0b1018);
        int padding = dp(16);
        content.setPadding(padding, dp(4), padding, dp(4));
        status = label(content, 14, false);
        chart = new WakeScoreChart(activity);
        content.addView(chart, new LinearLayout.LayoutParams(-1, dp(142)));
        if (embedded) chart.setVisibility(View.GONE);
        TextView heading = label(content, 15, false);
        heading.setText(R.string.voice_activity_title);
        heading.setTextColor(0xff80caff);
        journalState = label(content, 11, false); journalState.setVisibility(View.GONE);
        logScroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity); body.setOrientation(LinearLayout.VERTICAL);
        log = label(body, 12, true); log.setText(R.string.voice_activity_waiting);
        log.setLineSpacing(dp(3), 1f);
        localError = label(body, 12, true); localError.setTextColor(0xffffb4a8); localError.setVisibility(View.GONE);
        LinearLayout details = new LinearLayout(activity); details.setOrientation(LinearLayout.VERTICAL);
        score = label(details, 12, true);
        levels = label(details, 12, true);
        frequencies = label(details, 11, true);
        TextView explanation = label(details, 11, false); explanation.setText(R.string.voice_monitor_explanation);
        feedback = label(details, 11, true); feedback.setText(R.string.voice_feedback_waiting);
        ScrollView detailScroll = new ScrollView(activity); detailScroll.addView(details);
        content.addView(detailScroll, content.indexOfChild(heading), new LinearLayout.LayoutParams(-1, dp(190)));
        detailScroll.setVisibility(View.GONE);
        logScroll.addView(body);
        content.addView(logScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        completion = label(content, embedded ? 12 : 14, false);
        completion.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        completion.setText(R.string.voice_conversation_waiting);
        completion.setTextColor(0xff90a0b5);
        TextView title = new TextView(activity);
        title.setText(R.string.voice_activity_screen_title); title.setTextSize(18);
        title.setTextColor(Color.WHITE); title.setPadding(padding, padding, padding, dp(4));
        title.setBackgroundColor(0xff0b1018);
        LinearLayout titleBar = new LinearLayout(activity);
        titleBar.setOrientation(LinearLayout.HORIZONTAL); titleBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        titleBar.setBackgroundColor(0xff0b1018);
        titleBar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Button more = new android.widget.Button(activity);
        more.setText("⋯"); more.setTextSize(22); more.setTextColor(0xff90a0b5);
        more.setBackgroundColor(Color.TRANSPARENT);
        more.setContentDescription(activity.getString(R.string.voice_activity_technical));
        titleBar.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        more.setOnClickListener(v -> {
            detailScroll.setVisibility(detailScroll.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            if (detailScroll.getVisibility() == View.VISIBLE) readFeedbackStatus();
        });
        if (!embedded) {
            dialog = new AlertDialog.Builder(activity).setCustomTitle(titleBar)
                    .setView(content).setPositiveButton(android.R.string.ok, null).create();
            dialog.setOnDismissListener(ignored -> close());
        }
        render(null);
    }
    private int dp(int value) { return (int) (value * activity.getResources().getDisplayMetrics().density); }
    private TextView label(LinearLayout content, int size, boolean monospace) {
        TextView view = new TextView(activity); view.setTextSize(size); view.setTextIsSelectable(true);
        view.setTextColor(0xffd4deea);
        if (monospace) view.setTypeface(android.graphics.Typeface.MONOSPACE);
        view.setPadding(0, dp(5), 0, dp(5)); content.addView(view); return view;
    }
    void show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xff0b1018));
            dialog.getWindow().setLayout(-1, -1);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xff80caff);
        handler.post(tick); handler.post(connect);
    }
    void attach(LinearLayout host) {
        if (!embedded) throw new IllegalStateException("not_embedded");
        host.addView(content, new LinearLayout.LayoutParams(-1, -1));
        handler.post(tick); handler.post(connect);
    }
    private void readFeedbackStatus() {
        String owner = credentials.activityOwner();
        if (owner.isEmpty()) { feedback.setText(R.string.voice_feedback_unavailable); return; }
        reader.execute(() -> {
            String value;
            try {
                JSONObject report = VoiceFeedbackStatus.read(activity.getFilesDir(), owner);
                value = activity.getString(R.string.voice_feedback_summary,
                        report.getInt("local_count"), report.getInt("server_received_count"))
                        + "\n" + report.getJSONArray("recent").toString(2);
            } catch (Exception ignored) { value = activity.getString(R.string.voice_feedback_unavailable); }
            String text = value;
            handler.post(() -> {
                if (!closed && owner.equals(credentials.activityOwner())) feedback.setText(text);
            });
        });
    }
    private void connectActivity() {
        if (closed) return;
        activityReader.execute(() -> {
            try {
                credentials.subscribeActivity(new VoiceCredentials.ActivityListener() {
                    @Override public void changed(JSONObject event) {
                        handler.post(() -> {
                            if (closed) return;
                            if (!credentials.activityAuthorizationCurrent()) {
                                latestActivity = null; lastLog = ""; awakened = false;
                                log.setText(R.string.voice_activity_unavailable); return;
                            }
                            journalState.setVisibility(View.GONE);
                            if (!awakened) log.setText(R.string.voice_activity_waiting);
                            latestActivity = VoiceActivityText.merge(latestActivity, event);
                            if (event.optBoolean("working")) awakened = true;
                            renderActivity();
                        });
                    }
                    @Override public void unavailable() { handler.post(() -> activityUnavailable()); }
                });
            } catch (Exception ignored) { handler.post(() -> activityUnavailable()); }
        });
    }
    private void activityUnavailable() {
        if (closed) return;
        if (!credentials.activityAuthorizationCurrent()) {
            latestActivity = null; lastLog = ""; awakened = false;
        }
        if (lastLog.isEmpty()) log.setText(R.string.voice_activity_unavailable);
        journalState.setText(R.string.voice_activity_unavailable);
        journalState.setVisibility(View.VISIBLE);
        handler.removeCallbacks(connect); handler.postDelayed(connect, 5000);
    }
    private void renderActivity() {
        if (!awakened || latestActivity == null) return;
        renderCompletion();
        String text = VoiceActivityText.format(latestActivity, activity::getString);
        if (text.isEmpty() || text.equals(lastLog)) return;
        boolean follow = logScroll.getChildAt(0).getHeight() - logScroll.getScrollY() - logScroll.getHeight() < dp(40);
        log.setText(text); lastLog = text;
        if (follow) logScroll.post(() -> { if (!closed) logScroll.fullScroll(View.FOCUS_DOWN); });
    }
    private void renderError(JSONObject error) {
        if (error == null || error.optLong("at") <= lastErrorAt) return;
        lastErrorAt = error.optLong("at");
        String code = VoiceFailure.normalize(error.optString("code"));
        localError.setText(activity.getString(R.string.voice_error) + "\n"
                + VoiceService.failureLabel(activity, code) + "\n" + code);
        localError.setVisibility(View.VISIBLE);
        conversation.failed(); renderCompletion();
    }
    private void renderCompletion() {
        VoiceConversationState.State state = conversation.state();
        completion.setVisibility(state == VoiceConversationState.State.ACTIVE ? View.GONE : View.VISIBLE);
        int label = state == VoiceConversationState.State.FINISHED
                ? (latestActivity != null && latestActivity.optBoolean("working")
                    ? R.string.voice_conversation_running_after_end : R.string.voice_conversation_finished)
                : state == VoiceConversationState.State.INTERRUPTED ? R.string.voice_conversation_interrupted
                : state == VoiceConversationState.State.OFF ? R.string.voice_off : R.string.voice_conversation_waiting;
        if (state == VoiceConversationState.State.FINISHED
                && (latestActivity == null || !latestActivity.optBoolean("working"))) {
            if (VoiceFinishTrigger.AUDIO_LIMIT.equals(finishTrigger)) label = R.string.voice_conversation_ended_limit;
            else if (VoiceFinishTrigger.IDLE_20S.equals(finishTrigger)) label = R.string.voice_conversation_ended_idle;
        }
        completion.setText(label);
        completion.setTextColor(state == VoiceConversationState.State.FINISHED ? 0xff73efb1
                : state == VoiceConversationState.State.INTERRUPTED ? 0xffffb4a8 : 0xff90a0b5);
    }
    private void render(JSONObject row) {
        if (latestActivity != null && !credentials.activityAuthorizationCurrent()) {
            latestActivity = null; lastLog = ""; awakened = false;
            log.setText(R.string.voice_activity_unavailable);
        }
        try {
            if (row == null || !VoiceService.active) throw new IllegalStateException("no_fresh_capture");
            double rms = row.getDouble("rms_pcm"), peak = row.getDouble("peak_pcm");
            double rmsDb = row.getDouble("rms_db"), peakDb = row.getDouble("peak_db");
            double low = row.getDouble("low_db"), mid = row.getDouble("mid_db"), high = row.getDouble("high_db");
            for (double n : new double[]{rms, peak, rmsDb, peakDb, low, mid, high})
                if (!Double.isFinite(n)) throw new IllegalStateException("invalid_level");
            status.setText(row.optInt("silenced", -1) == 1 ? activity.getString(R.string.voice_monitor_silenced)
                    : VoiceService.label(activity, row.optString("phase")));
            levels.setText(activity.getString(R.string.voice_monitor_levels, rms, peak, rmsDb, peakDb));
            frequencies.setText(activity.getString(R.string.voice_monitor_frequencies, low, mid, high));
            long scoreAge = System.currentTimeMillis() - row.optLong("score_at_ms", 0);
            boolean freshScore = row.has("model_score") && scoreAge >= -2000 && scoreAge < 2000;
            if (freshScore) score.setText(activity.getString(R.string.voice_monitor_score,
                    row.getDouble("model_score"), row.getDouble("threshold"), row.getString("wake_engine")));
            else score.setText(R.string.voice_monitor_score_waiting);
            chart.update(row, freshScore);
            long nextWake = row.optLong("wake_count");
            finishTrigger = row.optString("finish_trigger");
            conversation.update(row.optString("phase"), nextWake);
            if (nextWake > 0 && nextWake != wakeCount) {
                awakened = true; localError.setVisibility(View.GONE); renderActivity();
            }
            wakeCount = nextWake; renderCompletion();
        } catch (Exception unavailable) {
            status.setText(R.string.voice_monitor_waiting);
            levels.setText("RMS: —\nPeak: —"); frequencies.setText("");
            score.setText(R.string.voice_monitor_score_waiting); chart.unavailable();
            if (!VoiceService.active) { conversation.update("off", wakeCount); renderCompletion(); }
        }
    }
    @Override public void close() {
        if (closed) return;
        closed = true; handler.removeCallbacks(tick); handler.removeCallbacks(connect);
        credentials.close(); reader.shutdownNow(); activityReader.shutdownNow();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        if (embedded && content.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) content.getParent()).removeView(content);
    }
}
