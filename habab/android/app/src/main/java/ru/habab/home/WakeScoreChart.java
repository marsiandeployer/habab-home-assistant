package ru.habab.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.ArrayDeque;
import java.util.Locale;
import org.json.JSONObject;

/** Twenty seconds of actual model observations and accepted wake events. */
final class WakeScoreChart extends View {
    private static final long WINDOW_MS = 20000;
    private static final class Point {
        final long at; final double score;
        Point(long at, double score) { this.at = at; this.score = score; }
    }
    private final ArrayDeque<Point> points = new ArrayDeque<>();
    private final ArrayDeque<Point> wakes = new ArrayDeque<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String session;
    private long sequence = -1, lastWake;
    private double threshold = Double.NaN;

    WakeScoreChart(Context context) {
        super(context); setBackgroundColor(0xff0b1018);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription(context.getString(R.string.voice_monitor_chart_description));
    }
    void update(JSONObject row, boolean freshScore) {
        String current = row.optString("session");
        if (!current.equals(session)) {
            points.clear(); wakes.clear(); sequence = -1; lastWake = 0; session = current;
        }
        long next = row.optLong("sequence", -1);
        if (next == sequence) return;
        sequence = next;
        threshold = row.optDouble("threshold", Double.NaN);
        points.add(new Point(row.optLong("at_ms"), freshScore ? row.optDouble("model_score", Double.NaN) : Double.NaN));
        long wakeAt = row.optLong("wake_at_ms");
        if (wakeAt > 0 && wakeAt != lastWake) {
            wakes.add(new Point(wakeAt, row.optDouble("wake_score", Double.NaN))); lastWake = wakeAt;
        }
        while (points.size() > 160) points.removeFirst();
        while (wakes.size() > 20) wakes.removeFirst();
        trim(System.currentTimeMillis()); invalidate();
    }
    void unavailable() { invalidate(); }
    private void trim(long now) {
        while (!points.isEmpty() && points.getFirst().at < now - WINDOW_MS) points.removeFirst();
        while (!wakes.isEmpty() && wakes.getFirst().at < now - WINDOW_MS) wakes.removeFirst();
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = System.currentTimeMillis(); trim(now);
        float density = getResources().getDisplayMetrics().density;
        float left = 26 * density, right = getWidth() - 8 * density;
        float top = 18 * density, bottom = getHeight() - 25 * density;
        paint.setTextSize(11 * density); paint.setStrokeWidth(density);
        for (float value : new float[]{0, .5f, 1}) {
            float y = bottom - value * (bottom - top);
            paint.setColor(0xff253043); canvas.drawLine(left, y, right, y, paint);
            paint.setColor(0xff8292a8); canvas.drawText(String.valueOf(value), 0, y + 4 * density, paint);
        }
        if (Double.isFinite(threshold) && threshold >= 0 && threshold <= 1) {
            float y = bottom - (float) threshold * (bottom - top);
            paint.setColor(0xffffb54d); paint.setStrokeWidth(2 * density);
            canvas.drawLine(left, y, right, y, paint);
            canvas.drawText(getContext().getString(R.string.voice_monitor_chart_threshold,
                    String.format(Locale.getDefault(), "%.3f", threshold)), left + 3 * density, y - 5 * density, paint);
        }
        Path path = new Path(); boolean connected = false;
        for (Point p : points) {
            if (!Double.isFinite(p.score) || p.score < 0 || p.score > 1) { connected = false; continue; }
            float x = left + (right - left) * (1 - (now - p.at) / (float) WINDOW_MS);
            float y = bottom - (float) p.score * (bottom - top);
            if (connected) path.lineTo(x, y); else { path.moveTo(x, y); connected = true; }
        }
        paint.setColor(0xff80caff); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f * density);
        canvas.drawPath(path, paint); paint.setStyle(Paint.Style.FILL);
        for (Point p : wakes) {
            float x = left + (right - left) * (1 - (now - p.at) / (float) WINDOW_MS);
            paint.setColor(0xff73efb1); canvas.drawLine(x, top, x, bottom, paint);
            if (Double.isFinite(p.score) && p.score >= 0 && p.score <= 1)
                canvas.drawCircle(x, bottom - (float) p.score * (bottom - top), 4 * density, paint);
        }
        paint.setColor(0xff8292a8);
        canvas.drawText(getContext().getString(R.string.voice_monitor_chart_past), left, getHeight() - 5 * density, paint);
        String current = getContext().getString(R.string.voice_monitor_chart_now);
        canvas.drawText(current, right - paint.measureText(current), getHeight() - 5 * density, paint);
    }
}
