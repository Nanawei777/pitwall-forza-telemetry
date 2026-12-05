package io.pitwall.fmtelemetry;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.ViewGroup.LayoutParams;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static io.pitwall.fmtelemetry.Graphics.*;

final class PhotoCalibration {
    private static final int MAX_PAIRS = 12;
    private final Activity activity;
    private final Dialog dialog;
    private final LapLog lap;
    private final Bitmap image;
    private final List<MapAlignment.PointPair> pairs = new ArrayList<>();
    private final LapCharts.Review review;
    private final LapCharts.Map route;
    private final Preview preview;
    private final TextView instruction;
    private final Button save, undo;
    private final float[] start;
    private final boolean borderless;
    private int pending = -1;
    private MapAlignment alignment;

    PhotoCalibration(Activity activity, LapLog lap, Bitmap image, String name, float[] start,
            boolean borderless, Consumer<MapAlignment> onSave) {
        this.activity = activity;
        this.lap = lap;
        this.image = image;
        this.start = start;
        this.borderless = borderless;
        review = new LapCharts.Review(lap, null, 0);
        review.start = start;
        if (start != null) pending = 0;
        dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));

        TextView title = text("对齐俯视图 · " + name, 17, TEXT);
        root.addView(title);
        instruction = text("", 13, MUTED);
        instruction.setPadding(0, dp(4), 0, dp(8));
        root.addView(instruction);

        LinearLayout work = new LinearLayout(activity);
        work.setBaselineAligned(false);
        root.addView(work, new LinearLayout.LayoutParams(-1, 0, 1));
        route = new LapCharts.Map(activity, review, null, null, null, this::pickRoute, () -> repaintRoute());
        preview = new Preview();
        LinearLayout routePanel = panel("驾驶日志", route);
        LinearLayout photoPanel = panel("俯视图", preview);
        work.addView(routePanel);
        work.addView(photoPanel);
        arrange(work, activity.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_PORTRAIT);
        work.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            boolean vertical = right - left < dp(500);
            if (vertical != (work.getOrientation() == LinearLayout.VERTICAL)) arrange(work, vertical);
        });

        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.END);
        root.addView(actions);
        actions.addView(button("取消", dialog::dismiss));
        actions.addView(button("恢复全图", () -> {
            review.route.reset();
            preview.zoom = 1;
            route.invalidate();
            preview.invalidate();
        }));
        undo = button("撤销取点", () -> {
            if (pending >= 0) pending = -1;
            else if (!pairs.isEmpty()) pairs.remove(pairs.size() - 1);
            if (start != null && pairs.isEmpty()) pending = 0;
            refresh();
        });
        actions.addView(undo);
        save = button("保存底图", () -> {
            if (alignment == null) return;
            onSave.accept(alignment);
            dialog.dismiss();
        });
        actions.addView(save);
        dialog.setContentView(root);
        refresh();
    }

    void show() {
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -1);
    }

    private void repaintRoute() { route.invalidate(); }

    private LinearLayout panel(String name, android.view.View view) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        if (!borderless) panel.setBackgroundColor(PANEL);
        TextView label = text(name, 13, TEXT);
        label.setPadding(dp(8), dp(5), 0, 0);
        panel.addView(label);
        panel.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        return panel;
    }

    private void arrange(LinearLayout work, boolean vertical) {
        work.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (int i = 0; i < work.getChildCount(); i++) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(vertical ? -1 : 0, vertical ? 0 : -1, 1);
            if (i > 0) {
                if (vertical) size.topMargin = dp(8);
                else size.leftMargin = dp(8);
            }
            work.getChildAt(i).setLayoutParams(size);
        }
    }

    private void pickRoute(int index) {
        if (pairs.size() == MAX_PAIRS || selectingStart()) return;
        review.index = index;
        pending = index;
        refresh();
    }

    private void pickPhoto(float u, float v) {
        if (pending < 0) return;
        float[] row = lap.values[pending];
        pairs.add(selectingStart() ? new MapAlignment.PointPair(u, v, start[0], start[1])
                : new MapAlignment.PointPair(u, v, row[LapLog.X], row[LapLog.Z]));
        pending = -1;
        refresh();
    }

    private void refresh() {
        alignment = null;
        String advice;
        if (selectingStart()) {
            advice = "游戏起终点已选中。请点右图（竖屏为下图）上同一条起终点线。";
        } else if (pending >= 0) {
            advice = "点击俯视图里的同一位置。双指可放大查看。";
        } else if (pairs.isEmpty()) {
            advice = "先点走线，再点俯视图里同一位置。至少选 3 组分散的地标。";
        } else {
            advice = "继续在走线上选新的地标。";
        }
        if (pairs.size() >= 3) {
            try {
                alignment = MapAlignment.fit(pairs, start != null);
                if (pending < 0 && pairs.size() == 3) advice = "核对俯视图中叠加的走线，可继续加点或保存。";
                if (pending < 0 && pairs.size() > 3) {
                    double maximum = 0;
                    for (MapAlignment.PointPair pair : pairs) maximum = Math.max(maximum, alignment.error(pair));
                    advice = String.format(Locale.ROOT, "所选点的最大偏差 %.1f m。请检查未选中的弯道是否贴合。", maximum);
                }
            } catch (IllegalArgumentException error) {
                advice = "请分散选择弯道和直道上的地标，避免都选在同一条直线上。";
            }
        }
        instruction.setText("已配对 " + pairs.size() + " 组  ·  " + advice);
        save.setEnabled(alignment != null && pending < 0);
        undo.setEnabled(!pairs.isEmpty() || pending >= 0 && !selectingStart());
        route.invalidate();
        preview.invalidate();
    }

    private boolean selectingStart() { return start != null && pairs.isEmpty(); }

    private TextView text(String value, int size, int color) {
        TextView result = new TextView(activity);
        result.setText(value);
        result.setTextSize(size);
        result.setTextColor(color);
        return result;
    }

    private Button button(String label, Runnable action) {
        Button button = new Button(activity);
        if (borderless) {
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
        }
        button.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48)));
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }

    private final class Preview extends LapCharts.GesturePlot {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF box = new RectF();
        private float zoom = 1, centerU = .5f, centerV = .5f;

        Preview() {
            super(activity);
            setContentDescription("在俯视图选择对应位置");
        }

        @Override protected void onDraw(Canvas canvas) {
            project();
            paint.setAlpha(255);
            canvas.drawBitmap(image, null, box, paint);
            if (alignment != null) {
                paint.setColor(COOL);
                paint.setStrokeWidth(dp(2));
                for (int i = 1; i < lap.values.length; i++) {
                    if (lap.hasGap(i - 1, i)) continue;
                    float[] a = lap.values[i - 1], b = lap.values[i];
                    canvas.drawLine(screenX(alignment.u(a[LapLog.X], a[LapLog.Z])),
                            screenY(alignment.v(a[LapLog.X], a[LapLog.Z])),
                            screenX(alignment.u(b[LapLog.X], b[LapLog.Z])),
                            screenY(alignment.v(b[LapLog.X], b[LapLog.Z])), paint);
                }
            }
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(10));
            for (int i = 0; i < pairs.size(); i++) {
                MapAlignment.PointPair pair = pairs.get(i);
                float x = screenX(pair.u), y = screenY(pair.v);
                paint.setColor(ACCENT);
                canvas.drawCircle(x, y, dp(7), paint);
                paint.setColor(BACKGROUND);
                canvas.drawText(Integer.toString(i + 1), x, y + dp(3), paint);
            }
        }

        private void project() {
            float fit = Math.min(getWidth() / (float) image.getWidth(), getHeight() / (float) image.getHeight());
            float width = image.getWidth() * fit * zoom, height = image.getHeight() * fit * zoom;
            float minU = width <= 0 ? .5f : Math.min(.5f, getWidth() / (2 * width));
            float minV = height <= 0 ? .5f : Math.min(.5f, getHeight() / (2 * height));
            centerU = LapViewport.clamp(centerU, minU, 1 - minU);
            centerV = LapViewport.clamp(centerV, minV, 1 - minV);
            float x = getWidth() / 2f - centerU * width, y = getHeight() / 2f - centerV * height;
            box.set(x, y, x + width, y + height);
        }

        private float screenX(double u) { return box.left + (float) u * box.width(); }
        private float screenY(double v) { return box.top + (float) v * box.height(); }

        @Override boolean canDrag(float dx, float dy) { return zoom > 1; }
        @Override void drag(float x, float y, float dx, float dy) { zoom(1, x - dx, y - dy, x, y); }

        @Override void zoom(float factor, float oldX, float oldY, float x, float y) {
            project();
            if (box.width() <= 0 || box.height() <= 0) return;
            float next = LapViewport.clamp(zoom * factor, 1, LapViewport.MAX_ZOOM);
            float ratio = next / zoom;
            centerU += (oldX - getWidth() / 2f) / box.width() - (x - getWidth() / 2f) / (ratio * box.width());
            centerV += (oldY - getHeight() / 2f) / box.height() - (y - getHeight() / 2f) / (ratio * box.height());
            zoom = next;
            invalidate();
        }

        @Override void tap(float x, float y) {
            if (box.contains(x, y)) pickPhoto((x - box.left) / box.width(), (y - box.top) / box.height());
        }
    }
}
