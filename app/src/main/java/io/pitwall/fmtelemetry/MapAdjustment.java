package io.pitwall.fmtelemetry;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

import static io.pitwall.fmtelemetry.Graphics.*;

final class MapAdjustment {
    private final Activity activity;
    private final Dialog dialog;
    private final float[] start;
    private final Overlay preview;
    private final TextView hint;
    private final boolean borderless;
    private boolean editing = true;

    MapAdjustment(Activity activity, TrackMap map, LapLog lap, float[] start, MapAlignment existing,
            boolean borderless, Runnable autoAlign, Consumer<MapAlignment> save) {
        this.activity = activity;
        this.start = start;
        this.borderless = borderless;
        dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        root.setPadding(dp(12), dp(6), dp(12), dp(6));
        TextView heading = new TextView(activity);
        heading.setText("微调赛道底图");
        heading.setTextColor(TEXT);
        heading.setTextSize(17);
        root.addView(heading);
        hint = new TextView(activity);
        hint.setTextColor(MUTED);
        root.addView(hint);
        preview = new Overlay(map, lap, existing);
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout controls = new LinearLayout(activity);
        controls.setGravity(Gravity.CENTER);
        Button mode = command(controls, "移动底图", () -> {
            editing = !editing;
            ((Button) controls.getChildAt(0)).setText(editing ? "移动底图" : "浏览地图");
            describe();
        });
        mode.setContentDescription("切换微调与浏览");
        if (start != null) command(controls, "看起点", preview::showStart);
        command(controls, "镜像", preview::mirror);
        command(controls, "重置", preview::reset);
        root.addView(controls);

        LinearLayout actions = new LinearLayout(activity);
        command(actions, "取消", dialog::dismiss);
        command(actions, "自动对齐", () -> {
            dialog.dismiss();
            autoAlign.run();
        });
        command(actions, "保存底图", () -> {
            dialog.dismiss();
            save.accept(preview.alignment);
        });
        root.addView(actions);
        describe();
        dialog.setContentView(root);
    }

    private void describe() {
        hint.setText(editing ? "青色为实跑走线。拖动灰线移动底图，双指旋转或调整比例。"
                : "拖动或双指缩放地图，查看起点和弯道的叠合情况。");
    }

    void show() {
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -1);
    }

    private Button command(LinearLayout row, String text, Runnable action) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextSize(12);
        button.setTextColor(TEXT);
        button.setBackgroundTintList(ColorStateList.valueOf(borderless ? android.graphics.Color.TRANSPARENT : INSET));
        button.setAllCaps(false);
        button.setPadding(dp(2), 0, dp(2), 0);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(44), 1);
        if (row.getChildCount() > 0) size.setMarginStart(dp(4));
        row.addView(button, size);
        return button;
    }

    private int dp(int size) { return Math.round(size * activity.getResources().getDisplayMetrics().density); }

    private final class Overlay extends View {
        private final Path source, driven = new Path(), screen = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final RectF bounds = new RectF();
        private final MapAlignment original;
        private MapAlignment alignment;
        private double centerX, centerZ, zoom = 1;
        private float lastX, lastY, lastSpan, lastAngle;

        Overlay(TrackMap map, LapLog lap, MapAlignment existing) {
            super(activity);
            setContentDescription("灰色赛道底图与青色游戏走线");
            source = LapCharts.Map.trackPath(map);
            boolean connected = false;
            for (int i = 0; i < lap.values.length; i++) {
                float x = lap.values[i][LapLog.X], z = lap.values[i][LapLog.Z];
                if (!Float.isFinite(x) || !Float.isFinite(z)) {
                    connected = false;
                    continue;
                }
                if (connected && !lap.hasGap(i - 1, i)) driven.lineTo(x, z);
                else driven.moveTo(x, z);
                connected = true;
            }
            driven.computeBounds(bounds, true);
            RectF reference = new RectF();
            source.computeBounds(reference, true);
            double width = Math.max(.1, reference.width() * map.aspect);
            double height = Math.max(.1, reference.height());
            double scale = Math.max(1, Math.max(bounds.width() / width, bounds.height() / height));
            double sx = map.aspect * scale;
            original = existing != null ? existing
                    : new MapAlignment(sx, 0, bounds.centerX() - sx * reference.centerX(),
                            0, -scale, bounds.centerY() + scale * reference.centerY());
            reset();
        }

        void reset() {
            alignment = original;
            centerX = bounds.centerX();
            centerZ = bounds.centerY();
            zoom = 1;
            invalidate();
        }

        void showStart() {
            centerX = start[0];
            centerZ = start[1];
            double fit = fitScale();
            zoom = fit > 0 ? Math.max(1, Math.min(64, Math.min(getWidth(), getHeight()) / (220 * fit))) : 1;
            invalidate();
        }

        void mirror() {
            double pivot = start == null ? centerX : start[0];
            alignment = new MapAlignment(-alignment.xx, -alignment.xy, 2 * pivot - alignment.x0,
                    alignment.zx, alignment.zy, alignment.z0);
            invalidate();
        }

        private double fitScale() {
            return Math.min((getWidth() - 2.0 * dp(10)) / Math.max(1, bounds.width()),
                    (getHeight() - 2.0 * dp(10)) / Math.max(1, bounds.height()));
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = (float) (fitScale() * zoom);
            if (!(scale > 0)) return;
            float left = getWidth() / 2f - (float) centerX * scale;
            float top = getHeight() / 2f + (float) centerZ * scale;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(dp(2));
            matrix.setValues(new float[]{(float) (alignment.xx * scale), (float) (alignment.xy * scale),
                    left + (float) (alignment.x0 * scale), (float) (-alignment.zx * scale),
                    (float) (-alignment.zy * scale), top - (float) (alignment.z0 * scale), 0, 0, 1});
            source.transform(matrix, screen);
            paint.setColor(0xffadb4bb);
            canvas.drawPath(screen, paint);
            matrix.setScale(scale, -scale);
            matrix.postTranslate(left, top);
            driven.transform(matrix, screen);
            paint.setColor(COMPARISON);
            paint.setStrokeWidth(dp(1));
            canvas.drawPath(screen, paint);
            if (start != null) {
                paint.setStrokeWidth(dp(2));
                canvas.drawCircle(left + start[0] * scale, top - start[1] * scale, dp(6), paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            int first = 0, second = 1;
            if (action == MotionEvent.ACTION_POINTER_UP) {
                int leaving = event.getActionIndex();
                first = leaving == 0 ? 1 : 0;
                second = leaving <= 1 ? 2 : 1;
            }
            float x = event.getX(first), y = event.getY(first);
            float span = 0, angle = 0;
            if (second < event.getPointerCount()) {
                float dx = event.getX(second) - x, dy = event.getY(second) - y;
                x += dx / 2;
                y += dy / 2;
                span = (float) Math.hypot(dx, dy);
                angle = (float) Math.atan2(-dy, dx);
            }
            if (action == MotionEvent.ACTION_MOVE) move(x, y, span, angle);
            lastX = x;
            lastY = y;
            lastSpan = span;
            lastAngle = angle;
            return true;
        }

        private void move(float x, float y, float span, float angle) {
            double scale = fitScale() * zoom;
            if (!(scale > 0)) return;
            double halfWidth = getWidth() / 2.0, halfHeight = getHeight() / 2.0;
            double oldX = centerX + (lastX - halfWidth) / scale;
            double oldZ = centerZ - (lastY - halfHeight) / scale;
            boolean pinch = span > dp(12) && lastSpan > dp(12);
            double ratio = pinch ? span / lastSpan : 1;
            if (!editing) {
                zoom = Math.max(1, Math.min(64, zoom * ratio));
                centerX = oldX - (x - halfWidth) / (fitScale() * zoom);
                centerZ = oldZ + (y - halfHeight) / (fitScale() * zoom);
            } else {
                double nextX = centerX + (x - halfWidth) / scale;
                double nextZ = centerZ - (y - halfHeight) / scale;
                double rotation = pinch ? angle - lastAngle : 0;
                double a = Math.cos(rotation) * ratio, b = Math.sin(rotation) * ratio;
                double dx = alignment.x0 - oldX, dz = alignment.z0 - oldZ;
                try {
                    alignment = new MapAlignment(a * alignment.xx - b * alignment.zx,
                            a * alignment.xy - b * alignment.zy, nextX + a * dx - b * dz,
                            b * alignment.xx + a * alignment.zx, b * alignment.xy + a * alignment.zy,
                            nextZ + b * dx + a * dz);
                } catch (IllegalArgumentException ignored) {
                    // Keep the previous transform if the gesture collapses the route.
                }
            }
            invalidate();
        }
    }
}
