package ru.habab.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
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

/** Numeric display of the existing voice capture. No microphone or voice session is started. */
final class VoiceMonitorDialog implements AutoCloseable {
    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final AtomicBoolean pending = new AtomicBoolean();
    private final TextView status, levels, frequencies, wake, score, decision;
    private final WakeScoreChart chart;
    private final File directory;
    private AlertDialog dialog;
    private volatile boolean closed;
    private long heartbeat;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed) return;
            if (pending.compareAndSet(false, true)) reader.execute(() -> {
                JSONObject row = null;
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
                    }
                } catch (Exception ignored) { /* Missing data is shown explicitly, never as zero. */ }
                JSONObject snapshot = row;
                handler.post(() -> {
                    pending.set(false);
                    if (!closed) render(snapshot);
                });
            });
            handler.postDelayed(this, 250);
        }
    };

    VoiceMonitorDialog(Activity activity) {
        this.activity = activity;
        directory = activity.getExternalFilesDir(null);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(android.graphics.Color.BLACK);
        int padding = (int) (20 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding / 2, padding, padding / 2);
        status = label(content, 16);
        decision = label(content, 18);
        score = label(content, 18);
        chart = new WakeScoreChart(activity);
        content.addView(chart, new LinearLayout.LayoutParams(-1, (int) (165 * activity.getResources().getDisplayMetrics().density)));
        TextView legend = label(content, 12); legend.setText(R.string.voice_monitor_chart_legend);
        wake = label(content, 14);
        TextView levelTitle = label(content, 16); levelTitle.setText(R.string.voice_monitor_level_title);
        levels = label(content, 17);
        frequencies = label(content, 13);
        TextView explanation = label(content, 12);
        explanation.setText(R.string.voice_monitor_explanation);
        ScrollView scroll = new ScrollView(activity); scroll.addView(content);
        TextView title = new TextView(activity);
        title.setText(R.string.voice_monitor_title); title.setTextSize(22);
        title.setTextColor(android.graphics.Color.WHITE);
        title.setPadding(padding, padding, padding, padding / 2);
        title.setBackgroundColor(android.graphics.Color.BLACK);
        dialog = new AlertDialog.Builder(activity).setCustomTitle(title)
                .setView(scroll).setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnDismissListener(ignored -> close());
        render(null);
    }

    private TextView label(LinearLayout content, int size) {
        TextView view = new TextView(activity); view.setTextSize(size); view.setTextIsSelectable(true);
        view.setTextColor(android.graphics.Color.WHITE);
        view.setTypeface(android.graphics.Typeface.MONOSPACE);
        view.setPadding(0, 12, 0, 12); content.addView(view); return view;
    }
    void show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK));
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(android.graphics.Color.WHITE);
        handler.post(tick);
    }

    private void render(JSONObject row) {
        try {
            if (row == null || !VoiceService.active) throw new IllegalStateException("no_fresh_capture");
            double rms = row.getDouble("rms_pcm"), peak = row.getDouble("peak_pcm");
            double rmsDb = row.getDouble("rms_db"), peakDb = row.getDouble("peak_db");
            double low = row.getDouble("low_db"), mid = row.getDouble("mid_db"), high = row.getDouble("high_db");
            for (double n : new double[]{rms, peak, rmsDb, peakDb, low, mid, high})
                if (!Double.isFinite(n)) throw new IllegalStateException("invalid_level");
            status.setText(row.optInt("silenced", -1) == 1 ? activity.getString(R.string.voice_monitor_silenced)
                    : activity.getString(R.string.voice_monitor_status, VoiceService.label(activity, row.optString("phase"))));
            levels.setText(activity.getString(R.string.voice_monitor_levels, rms, peak, rmsDb, peakDb));
            frequencies.setText(activity.getString(R.string.voice_monitor_frequencies, low, mid, high));
            wake.setText(activity.getString(R.string.voice_monitor_wake, row.getLong("wake_count")));
            long scoreAge = System.currentTimeMillis() - row.optLong("score_at_ms", 0);
            boolean freshScore = row.has("model_score") && scoreAge >= -2000 && scoreAge < 2000;
            if (freshScore)
                score.setText(activity.getString(R.string.voice_monitor_score,
                        row.getDouble("model_score"), row.getDouble("threshold"), row.getString("wake_engine")));
            else score.setText(R.string.voice_monitor_score_waiting);
            chart.update(row, freshScore);
            long wakeAge = System.currentTimeMillis() - row.optLong("wake_at_ms");
            if (wakeAge >= 0 && wakeAge < 5000) {
                decision.setText(R.string.voice_monitor_decision_accepted);
                decision.setTextColor(0xff73efb1);
            } else if (freshScore) {
                decision.setText(row.getDouble("model_score") >= row.getDouble("threshold")
                        ? R.string.voice_monitor_decision_above : R.string.voice_monitor_decision_below);
                decision.setTextColor(android.graphics.Color.WHITE);
            } else {
                decision.setText(R.string.voice_monitor_decision_waiting);
                decision.setTextColor(0xffffb54d);
            }
            if (row.has("wake_score") && row.optLong("wake_at_ms") > 0)
                wake.setText(activity.getString(R.string.voice_monitor_last_accept,
                        row.getLong("wake_count"), row.getDouble("wake_score")));
        } catch (Exception unavailable) {
            status.setText(R.string.voice_monitor_waiting);
            levels.setText("RMS: —\nPeak: —"); frequencies.setText(""); wake.setText("");
            score.setText(R.string.voice_monitor_score_waiting);
            decision.setText(R.string.voice_monitor_decision_waiting); chart.unavailable();
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true; handler.removeCallbacks(tick); reader.shutdownNow();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        // The 15-second heartbeat lease expires; other viewers are not interrupted.
    }
}
