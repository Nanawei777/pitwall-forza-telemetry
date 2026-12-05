package io.pitwall.fmtelemetry;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static io.pitwall.fmtelemetry.Graphics.*;
import static io.pitwall.fmtelemetry.LapLog.*;

final class LapCharts {
    private static final Ink[] WHEEL_COLORS = {Ink.COOL, Ink.WARM, Ink.ACCENT, Ink.LILAC};
    private static final int[] REFERENCE_COLORS = {COMPARISON, 0xffc795ff, 0xff76edb7, 0xff8d9fff};
    private static final String[] WHEEL_LABELS = {"左前", "右前", "左后", "右后"};
    private static final int ROAD = 0xff50565c, ROAD_EDGE = 0xffa6adb3, KERB_COLOR = 0xffded4b8;

    private enum Ink {
        ACCENT, COOL, WARM, TEXT, MUTED, BRAKE, LILAC;

        int color(boolean comparing) {
            switch (this) {
                case ACCENT: return comparing ? COMPARISON_MAIN : Graphics.ACCENT;
                case COOL: return comparing ? 0xffffaa6c : Graphics.COOL;
                case WARM: return comparing ? 0xffff9ba9 : Graphics.WARM;
                case TEXT: return Graphics.TEXT;
                case MUTED: return Graphics.MUTED;
                case BRAKE: return Graphics.BRAKE;
                default: return 0xffe6b2e2;
            }
        }
    }

    enum Mode {
        DRIVING("驾驶", new Panel("车速 · km/h", 0, 0, new int[]{SPEED},
                "油门实线 / 滑行虚线 / 刹车实线", Ink.ACCENT, Ink.MUTED, Ink.BRAKE),
                new Panel("转向 · %", -100, 100, new int[]{STEER}, "左负右正", Ink.COOL),
                new Panel("转速 · rpm", 0, 0, new int[]{RPM}, "转速", Ink.WARM),
                new Panel("挡位", -1, 1, new int[]{GEAR}, "R = −1 · N = 0", Ink.TEXT)),
        PEDALS("踏板", new Panel("油门 / 刹车 · %", 0, 100, new int[]{THROTTLE, LapLog.BRAKE},
                "油门 / 刹车", Ink.ACCENT, Ink.BRAKE)),
        FORCE("G 力", new Panel("车身 G 力", -1, 1, new int[]{LATERAL, LONGITUDINAL, TOTAL_G},
                "横向 / 纵向 / 总 G", Ink.COOL, Ink.WARM, Ink.ACCENT)),
        TEMPS("胎温", wheels("四轮温度 · °C", TEMP, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)),
        TREAD_LEFT("余量", wheels("四轮余量 · %", TREAD, 0, 100)),
        TIRE_SLIP("滑移", wheels("四轮综合滑移", SLIP, 0, 1)),
        DELTA("时间差", new Panel("累计时间差 · 秒", -.1f, .1f, new int[0], "本圈 − 对比圈", Ink.ACCENT));

        final String label;
        final Panel[] panels;

        Mode(String label, Panel... panels) {
            this.label = label;
            this.panels = panels;
        }

        private static Panel wheels(String title, int offset, float min, float max) {
            return new Panel(title, min, max, new int[]{offset, offset + 1, offset + 2, offset + 3},
                    String.join(" / ", WHEEL_LABELS), WHEEL_COLORS);
        }
    }

    private static final class PedalPaths {
        private final Path throttle = new Path(), coast = new Path(), brake = new Path();
        private final DashPathEffect dash;
        private LapLog.Pedal previous;

        PedalPaths(float density) {
            dash = new DashPathEffect(new float[]{6 * density, 4 * density}, 0);
        }

        void reset() {
            throttle.rewind();
            coast.rewind();
            brake.rewind();
            previous = null;
        }

        void gap() {
            previous = null;
        }

        void add(LapLog.Pedal pedal, float x0, float y0, float x1, float y1) {
            Path path = pedal == LapLog.Pedal.THROTTLE ? throttle : pedal == LapLog.Pedal.COAST ? coast : brake;
            if (pedal != previous) path.moveTo(x0, y0);
            path.lineTo(x1, y1);
            previous = pedal;
        }

        void draw(Canvas c, Paint paint, float width, boolean comparing) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            paint.setColor(comparing ? COMPARISON_MAIN : ACCENT);
            c.drawPath(throttle, paint);
            paint.setColor(MUTED);
            paint.setPathEffect(dash);
            c.drawPath(coast, paint);
            paint.setPathEffect(null);
            paint.setColor(Graphics.BRAKE);
            c.drawPath(brake, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    static final class Panel {
        final String title, legend;
        final float min, max;
        final int[] channels;
        private final Ink[] colors;
        private final int seriesIndex;

        Panel(String title, float min, float max, int[] channels, String legend, Ink... colors) {
            this(title, min, max, channels, legend, 0, colors);
        }

        private Panel(String title, float min, float max, int[] channels, String legend, int seriesIndex, Ink... colors) {
            this.title = title;
            this.min = min;
            this.max = max;
            this.channels = channels;
            this.legend = legend;
            this.colors = colors;
            this.seriesIndex = seriesIndex;
        }

        int color(int index, boolean comparing) {
            return colors[Math.min(index, colors.length - 1)].color(comparing);
        }

        int referenceColor(int index) { return REFERENCE_COLORS[seriesIndex + index]; }

        Panel singleSeries(int index, String name) {
            return new Panel(title + " · " + name, min, max, new int[]{channels[index]}, name, index, colors[index]);
        }
    }

    static final class Review {
        final LapLog main, reference;
        final float[] aligned, delta, axis;
        final boolean distance;
        final LapViewport.Curve curve;
        final LapViewport.Route route;
        final LapPlayback playback;
        boolean following;
        float[] start;
        int index;

        Review(LapLog main, LapLog reference, int index) {
            this(main, reference, index, null);
        }

        Review(Review previous, LapLog reference) {
            this(previous.main, reference, previous.index, previous);
        }

        private Review(LapLog main, LapLog reference, int index, Review previous) {
            this.main = main;
            this.reference = reference;
            start = previous == null ? null : previous.start;
            playback = previous == null ? new LapPlayback(main) : previous.playback;
            following = previous != null && previous.following;
            distance = main.length() > 1;
            axis = distance ? main.meters : times(main);
            curve = previous == null ? new LapViewport.Curve(Math.max(1, axis[axis.length - 1]), distance)
                    : previous.curve;
            route = previous == null ? new LapViewport.Route() : previous.route;
            aligned = reference == null || !distance ? null : main.align(reference);
            delta = aligned == null ? null : new float[axis.length];
            if (delta != null) {
                for (int i = 0; i < axis.length; i++) {
                    delta[i] = main.values[i][TIME] - reference.timeAt(aligned, axis[i]);
                }
            }
            this.index = Math.max(0, Math.min(main.values.length - 1, index));
        }

        private static float[] times(LapLog log) {
            float[] result = new float[log.values.length];
            for (int i = 0; i < result.length; i++) result[i] = log.values[i][TIME];
            return result;
        }
    }

    abstract static class GesturePlot extends View {
        private final int slop;
        private float touchX, touchY, lastX, lastY, span;
        private boolean moved, dragging;

        GesturePlot(Context context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        abstract boolean canDrag(float dx, float dy);
        abstract void drag(float x, float y, float dx, float dy);
        abstract void zoom(float factor, float oldX, float oldY, float x, float y);
        abstract void tap(float x, float y);

        boolean captureOnDown() { return false; }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    moved = false;
                    point(event, -1, false);
                    if (captureOnDown()) getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    moved = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    point(event, -1, false);
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    point(event, event.getActionIndex(), false);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() > 1) {
                        point(event, -1, true);
                        break;
                    }
                    float x = event.getX(), y = event.getY();
                    float dx = x - touchX, dy = y - touchY;
                    if (!dragging && Math.hypot(dx, dy) > slop) {
                        moved = true;
                        dragging = canDrag(dx, dy);
                        if (dragging) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) drag(x, y, x - lastX, y - lastY);
                    lastX = x;
                    lastY = y;
                    break;
                case MotionEvent.ACTION_UP:
                    if (!moved) {
                        tap(event.getX(), event.getY());
                        performClick();
                    }
                    getParent().requestDisallowInterceptTouchEvent(false);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    break;
                default:
                    break;
            }
            return true;
        }

        private void point(MotionEvent event, int skip, boolean scale) {
            int first = skip == 0 ? 1 : 0;
            int second = first + 1 == skip ? first + 2 : first + 1;
            float x = event.getX(first), y = event.getY(first);
            if (second >= event.getPointerCount()) {
                touchX = lastX = x;
                touchY = lastY = y;
                span = 0;
                dragging = false;
                return;
            }
            float dx = event.getX(second) - x, dy = event.getY(second) - y;
            float nextSpan = (float) Math.hypot(dx, dy);
            x += dx / 2;
            y += dy / 2;
            if (scale && span >= slop && nextSpan >= slop) zoom(nextSpan / span, lastX, lastY, x, y);
            lastX = x;
            lastY = y;
            span = nextSpan;
        }

        @Override public boolean performClick() {
            return super.performClick();
        }
    }

    static final class Trace extends GesturePlot {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Review review;
        private final Panel panel;
        private final IntConsumer seek;
        private final Runnable redraw;
        private final float density;
        private final DashPathEffect dash;
        private final PedalPaths pedalPaths;
        private float plotLeft, plotRight;
        private float low, high;

        Trace(Context context, Review review, Panel panel, IntConsumer seek, Runnable redraw) {
            super(context);
            this.review = review;
            this.panel = panel;
            this.seek = seek;
            this.redraw = redraw;
            density = getResources().getDisplayMetrics().density;
            dash = new DashPathEffect(new float[]{4 * density, 3 * density}, 0);
            pedalPaths = new PedalPaths(density);
            setContentDescription(panel.title + " " + panel.legend);
            calculateRange();
        }

        private void calculateRange() {
            low = panel.min;
            high = panel.max;
            if (review.delta != null && panel.channels.length == 0) {
                for (float v : review.delta) expand(v);
            }
            for (int channel : panel.channels) {
                for (float[] row : review.main.values) expand(row[channel]);
                if (review.aligned != null) {
                    for (float[] row : review.reference.values) expand(row[channel]);
                }
            }
            if (!Float.isFinite(low) || !Float.isFinite(high)) {
                low = 0;
                high = 1;
            } else if (high <= low) {
                high = low + 1;
            }
        }

        private void expand(float value) {
            if (!Float.isFinite(value)) return;
            low = Math.min(low, value);
            high = Math.max(high, value);
        }

        @Override protected void onDraw(Canvas c) {
            plotLeft = 43 * density;
            plotRight = getWidth() - 10 * density;
            float top = 9 * density;
            float bottom = getHeight() - 20 * density;
            if (plotRight <= plotLeft || bottom <= top) return;
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(10 * density);
            paint.setStrokeWidth(density);
            paint.setTextAlign(Paint.Align.RIGHT);
            for (int i = 0; i <= 2; i++) {
                float y = top + i * (bottom - top) / 2;
                paint.setColor(BORDER);
                c.drawLine(plotLeft, y, plotRight, y, paint);
                paint.setColor(MUTED);
                c.drawText(tick(high - i * (high - low) / 2), plotLeft - 5 * density, y + 4 * density, paint);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i <= 3; i++) {
                float p = i / 3f;
                float x = plotLeft + p * (plotRight - plotLeft);
                paint.setColor(BORDER);
                c.drawLine(x, top, x, bottom, paint);
                paint.setColor(MUTED);
                if (i == 3) paint.setTextAlign(Paint.Align.RIGHT);
                float value = review.curve.at(p);
                String position = review.distance || review.curve.span >= 6 ? Integer.toString((int) value)
                        : String.format(Locale.ROOT, "%.1f", value);
                c.drawText(position + (review.distance ? " m" : " s"),
                        x, bottom + 14 * density, paint);
            }
            c.save();
            c.clipRect(plotLeft, top, plotRight, bottom);
            if (panel.channels.length == 0 && review.delta != null) {
                drawLine(c, review.main, review.axis, -1, ACCENT, top, bottom, false);
            }
            for (int i = 0; i < panel.channels.length; i++) {
                if (review.aligned != null) {
                    drawLine(c, review.reference, review.aligned, panel.channels[i],
                            panel.referenceColor(i), top, bottom, true);
                }
                if (panel.channels[i] == SPEED) drawSpeed(c, top, bottom);
                else drawLine(c, review.main, review.axis, panel.channels[i],
                            panel.color(i, review.aligned != null), top, bottom, false);
            }
            paint.setStrokeWidth(density);
            paint.setColor(TEXT);
            c.drawLine(screenX(review.axis[review.index]), top, screenX(review.axis[review.index]), bottom, paint);
            c.restore();
        }

        private void drawSpeed(Canvas c, float top, float bottom) {
            pedalPaths.reset();
            int start = Math.max(1, after(review.axis, review.curve.start));
            int end = upperBound(review.axis, review.curve.at(1));
            for (int i = start; i <= end; i++) {
                float[] a = review.main.values[i - 1], b = review.main.values[i];
                if (!Float.isFinite(a[SPEED]) || !Float.isFinite(b[SPEED])
                        || review.main.hasGap(i - 1, i)) {
                    pedalPaths.gap();
                    continue;
                }
                pedalPaths.add(LapLog.pedal(b), screenX(review.axis[i - 1]),
                        bottom - (a[SPEED] - low) * (bottom - top) / (high - low),
                        screenX(review.axis[i]), bottom - (b[SPEED] - low) * (bottom - top) / (high - low));
            }
            pedalPaths.draw(c, paint, 2 * density, review.aligned != null);
        }

        private void drawLine(Canvas c, LapLog log, float[] x, int channel, int color, float top,
                float bottom, boolean compare) {
            path.rewind();
            int start = Math.max(0, after(x, review.curve.start) - 1);
            int end = upperBound(x, review.curve.at(1));
            int stride = Math.max(1, (end - start) / Math.max(1, getWidth() * 2));
            int previous = -1;
            for (int i = start; ; i = Math.min(end, i + stride)) {
                float value = channel < 0 ? review.delta[i] : log.values[i][channel];
                if (!Float.isFinite(value)) {
                    previous = -1;
                } else {
                    float px = screenX(x[i]);
                    float py = bottom - (value - low) * (bottom - top) / (high - low);
                    if (previous < 0 || log.hasGap(previous, i)) {
                        path.moveTo(px, py);
                    } else if (channel == GEAR) {
                        float previousGearY = bottom - (log.values[previous][GEAR] - low)
                                * (bottom - top) / (high - low);
                        path.lineTo(px, previousGearY);
                        path.lineTo(px, py);
                    } else {
                        path.lineTo(px, py);
                    }
                    previous = i;
                }
                if (i == end) break;
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((compare ? 3.6f : 1.9f) * density);
            paint.setColor(color);
            paint.setPathEffect(compare ? dash : null);
            c.drawPath(path, paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
        }

        private float screenX(float x) {
            return plotLeft + review.curve.fraction(x) * (plotRight - plotLeft);
        }

        private static String tick(float value) {
            return Math.abs(value) > 9 ? Integer.toString(Math.round(value))
                    : String.format(Locale.ROOT, "%.1f", value);
        }

        @Override boolean canDrag(float dx, float dy) {
            return Math.abs(dx) > Math.abs(dy);
        }

        @Override void drag(float x, float y, float dx, float dy) {
            if (!review.curve.zoomed()) {
                tap(x, y);
                return;
            }
            review.curve.pan(dx / Math.max(1, plotRight - plotLeft));
            redraw.run();
        }

        @Override void zoom(float factor, float oldX, float oldY, float x, float y) {
            review.curve.scale(factor, plotFraction(oldX), plotFraction(x));
            redraw.run();
        }

        @Override void tap(float x, float y) {
            seek.accept(nearest(review.axis, review.curve.at(plotFraction(x))));
        }

        private float plotFraction(float x) {
            return unit((x - plotLeft) / Math.max(1, plotRight - plotLeft));
        }
    }

    static final class ReferenceMap extends GesturePlot {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix projection = new Matrix();
        private final Path road, edges, screen = new Path();
        private final LapViewport.Route viewport;
        private final float aspect, padding;
        private final boolean filled;
        private final RectF mapBounds = new RectF();
        private final float[] selectedLine = new float[4];
        private TrackMap widthMap;
        private TrackMap.Section selectedWidth;
        private Consumer<Float> widthSelected;

        ReferenceMap(Context context, TrackMap map, LapViewport.Route viewport) {
            this(context, viewport, Map.trackPath(map), map.measured(), map.worldCoordinates || map.realReference(), map.aspect);
            if (map.realReference()) widthMap = map;
            setContentDescription(map.realReference() ? "现实参考赛道路面" : "赛道路线示意图");
        }

        ReferenceMap(Context context, TrackLayout layout, LapViewport.Route viewport) {
            this(context, viewport, calibrationPaths(layout), true, true, 1);
            setContentDescription("沿左右边线标定的赛道路面");
        }

        private ReferenceMap(Context context, LapViewport.Route viewport, Path road, boolean filled,
                boolean worldCoordinates, float aspect) {
            this(context, viewport, new Path[]{road, road}, filled, worldCoordinates, aspect);
        }

        private ReferenceMap(Context context, LapViewport.Route viewport, Path[] paths, boolean filled,
                boolean worldCoordinates, float sourceAspect) {
            super(context);
            this.viewport = viewport;
            this.filled = filled;
            road = paths[0];
            edges = paths[1];
            if (worldCoordinates) {
                road.computeBounds(mapBounds, true);
                float width = Math.max(1, mapBounds.width()), height = Math.max(1, mapBounds.height());
                Matrix normalize = new Matrix();
                normalize.setTranslate(-mapBounds.left, -mapBounds.bottom);
                normalize.postScale(1 / width, -1 / height);
                road.transform(normalize);
                if (edges != road) edges.transform(normalize);
                aspect = width / height;
            } else {
                aspect = sourceAspect;
            }
            padding = 10 * getResources().getDisplayMetrics().density;
        }

        private static Path[] calibrationPaths(TrackLayout layout) {
            Path road = new Path(), edges = new Path();
            TrackLayout.Section[] sections = layout.sections;
            for (int i = layout.closed ? 0 : 1; i < sections.length; i++) {
                TrackLayout.Section a = sections[i == 0 ? sections.length - 1 : i - 1], b = sections[i];
                if (a == null || !a.connects(b)) continue;
                road.moveTo(a.left.x, a.left.z);
                road.lineTo(b.left.x, b.left.z);
                road.lineTo(b.right.x, b.right.z);
                road.lineTo(a.right.x, a.right.z);
                road.close();
                edges.moveTo(a.left.x, a.left.z);
                edges.lineTo(b.left.x, b.left.z);
                edges.moveTo(a.right.x, a.right.z);
                edges.lineTo(b.right.x, b.right.z);
            }
            return new Path[]{road, edges};
        }

        @Override protected void onDraw(Canvas canvas) {
            float height = fitHeight() * viewport.zoom;
            if (height <= 0) return;
            float width = height * aspect;
            float centerX = viewport.zoomed() ? viewport.centerX : .5f;
            float centerY = viewport.zoomed() ? viewport.centerZ : .5f;
            projection.setScale(width, height);
            projection.postTranslate(getWidth() / 2f - width * centerX, getHeight() / 2f - height * centerY);
            road.transform(projection, screen);
            if (filled) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ROAD);
                canvas.drawPath(screen, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(padding / (filled ? 8 : 5));
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(ROAD_EDGE);
            if (edges != road) edges.transform(projection, screen);
            canvas.drawPath(screen, paint);
            if (selectedWidth != null) {
                selectedLine[0] = (selectedWidth.ax - mapBounds.left) / mapBounds.width();
                selectedLine[1] = (mapBounds.bottom - selectedWidth.az) / mapBounds.height();
                selectedLine[2] = (selectedWidth.bx - mapBounds.left) / mapBounds.width();
                selectedLine[3] = (mapBounds.bottom - selectedWidth.bz) / mapBounds.height();
                projection.mapPoints(selectedLine);
                paint.setColor(ACCENT);
                paint.setStrokeWidth(padding / 6);
                canvas.drawLine(selectedLine[0], selectedLine[1], selectedLine[2], selectedLine[3], paint);
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < selectedLine.length; i += 2) {
                    canvas.drawCircle(selectedLine[i], selectedLine[i + 1], padding / 4, paint);
                }
            }
        }

        private float fitHeight() {
            return Math.min(getHeight() - 2 * padding, (getWidth() - 2 * padding) / aspect);
        }

        @Override boolean captureOnDown() { return viewport.zoomed(); }
        @Override boolean canDrag(float dx, float dy) { return viewport.zoomed(); }

        void onWidthSelected(Consumer<Float> listener) { widthSelected = listener; }

        @Override void tap(float x, float y) {
            if (widthMap == null || widthSelected == null) return;
            float height = fitHeight() * viewport.zoom;
            if (!(height > 0)) return;
            float u = (viewport.zoomed() ? viewport.centerX : .5f) + (x - getWidth() / 2f) / (height * aspect);
            float v = (viewport.zoomed() ? viewport.centerZ : .5f) + (y - getHeight() / 2f) / height;
            selectedWidth = widthMap.nearestSection(mapBounds.left + u * mapBounds.width(),
                    mapBounds.bottom - v * mapBounds.height());
            widthSelected.accept(selectedWidth == null ? Float.NaN : selectedWidth.width());
            invalidate();
        }

        @Override void drag(float x, float y, float dx, float dy) {
            zoom(1, x - dx, y - dy, x, y);
        }

        @Override void zoom(float factor, float oldX, float oldY, float x, float y) {
            float fit = fitHeight();
            if (fit <= 0) return;
            float previous = viewport.zoom;
            float next = LapViewport.clamp(previous * factor, 1, LapViewport.MAX_ZOOM);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float centerX = viewport.zoomed() ? viewport.centerX : .5f;
            float centerY = viewport.zoomed() ? viewport.centerZ : .5f;
            viewport.centerX = LapViewport.clamp(centerX + (oldX - cx) / (fit * previous * aspect)
                    - (x - cx) / (fit * next * aspect), 0, 1);
            viewport.centerZ = LapViewport.clamp(centerY + (oldY - cy) / (fit * previous)
                    - (y - cy) / (fit * next), 0, 1);
            viewport.zoom = next;
            invalidate();
        }

        void zoomBy(double factor) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            zoom((float) factor, x, y, x, y);
        }

        void resetZoom() {
            viewport.reset();
            invalidate();
        }
    }

    static final class Map extends GesturePlot {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path centerline = new Path(), edges = new Path(), surface = new Path();
        private final Path referencePath = new Path();
        private final DashPathEffect comparisonDash;
        private final Path trackShape;
        private final Matrix projection = new Matrix();
        private final float[] transform = new float[9];
        private final Review review;
        private final TrackLayout layout;
        private final TrackOutline outline;
        private final TrackMap track;
        private final IntConsumer seek;
        private final Runnable redraw;
        private final float density;
        private final PedalPaths pedalPaths;
        private float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        private float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        private float fitScale, scale, centerX, centerZ;

        Map(Context context, Review review, TrackLayout layout, TrackOutline outline, TrackMap track,
                IntConsumer seek, Runnable redraw) {
            super(context);
            this.review = review;
            this.layout = layout;
            this.outline = outline;
            this.track = track;
            trackShape = track == null ? null : trackPath(track);
            transform[8] = 1;
            this.seek = seek;
            this.redraw = redraw;
            density = getResources().getDisplayMetrics().density;
            comparisonDash = new DashPathEffect(new float[]{7 * density, 4 * density}, 0);
            pedalPaths = new PedalPaths(density);
            setContentDescription(track != null || outline != null || layout != null
                    ? "赛道路面和车辆行驶轨迹" : "车辆行驶轨迹");
            bounds(review.main);
            if (review.reference != null) bounds(review.reference);
            if (layout != null) {
                for (TrackLayout.Section section : layout.sections) {
                    if (section == null) continue;
                    include(section.left.x, section.left.z);
                    include(section.right.x, section.right.z);
                }
            }
            if (outline != null) {
                for (float[] point : outline.points) {
                    if (point != null) include(point[TrackOutline.X], point[TrackOutline.Z]);
                }
            }
            if (track != null) {
                float[] guide = track.guide();
                if (!track.measured() && guide != null) {
                    for (int i = 0; i < guide.length; i += 2) include(guide[i], guide[i + 1]);
                } else {
                    for (float[] ring : track.contours) {
                        for (int i = 0; i < ring.length; i += 2) include(ring[i], ring[i + 1]);
                    }
                }
            }
        }

        static Path trackPath(TrackMap track) {
            Path path = new Path();
            float[] guide = track.guide();
            if (!track.measured() && guide != null) {
                addRing(path, guide);
                return path;
            }
            path.setFillType(Path.FillType.EVEN_ODD);
            for (float[] ring : track.contours) addRing(path, ring);
            return path;
        }

        private static void addRing(Path path, float[] ring) {
            path.moveTo(ring[0], ring[1]);
            for (int i = 2; i < ring.length; i += 2) path.lineTo(ring[i], ring[i + 1]);
            path.close();
        }

        private void bounds(LapLog log) {
            for (float[] row : log.values) {
                if (!Float.isFinite(row[LapLog.X]) || !Float.isFinite(row[LapLog.Z])) continue;
                include(row[LapLog.X], row[LapLog.Z]);
            }
        }

        private void include(float x, float z) {
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }

        @Override protected void onDraw(Canvas c) {
            if (!hasRoute()) {
                paint.setColor(MUTED);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(13 * density);
                c.drawText("没有可用的走线坐标", getWidth() / 2f, getHeight() / 2f, paint);
                return;
            }
            updateProjection();
            if (fitScale <= 0) return;
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (trackShape != null) drawTrack(c);
            else if (outline != null || layout != null) drawCourse(c);
            if (review.reference != null) route(c, review.reference, true);
            route(c, review.main, false);
            drawKerbs(c);
            drawStart(c);
            float[] active = review.main.values[review.index];
            boolean vehicleCentered = review.following && review.playback.positionAvailable();
            float px = vehicleCentered ? getWidth() / 2f : x(active);
            float py = vehicleCentered ? getHeight() / 2f : y(active);
            if (!Float.isFinite(px) || !Float.isFinite(py)) return;
            TrackMap.Section section = sectionAt(active);
            if (section != null && section.width() * scale >= 7 * density) {
                paint.setColor(0xffced4d9);
                paint.setStrokeWidth(density);
                c.drawLine(x(section.ax), y(section.az), x(section.bx), y(section.bz), paint);
            }
            paint.setColor(INSET);
            c.drawCircle(px, py, 6 * density, paint);
            paint.setColor(TEXT);
            c.drawCircle(px, py, 3.5f * density, paint);
        }

        private void drawStart(Canvas canvas) {
            if (review.start == null) return;
            float px = x(review.start[0]), py = y(review.start[1]);
            if (!segmentVisible(px, py, px, py)) return;
            paint.setColor(BACKGROUND);
            canvas.drawCircle(px, py, 5.5f * density, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(TEXT);
            paint.setStrokeWidth(1.4f * density);
            canvas.drawCircle(px, py, 4.5f * density, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        TrackMap.Section sectionAt(float[] row) {
            return track == null ? null : track.nearestSection(row[LapLog.X], row[LapLog.Z]);
        }

        private void drawTrack(Canvas canvas) {
            transform[0] = scale;
            transform[2] = x(0);
            transform[4] = -scale;
            transform[5] = y(0);
            projection.setValues(transform);
            trackShape.transform(projection, surface);
            if (track.measured()) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ROAD);
                canvas.drawPath(surface, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((track.measured() ? 1 : 1.4f) * density);
            paint.setColor(ROAD_EDGE);
            canvas.drawPath(surface, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawCourse(Canvas canvas) {
            centerline.rewind();
            edges.rewind();
            surface.rewind();
            surface.setFillType(Path.FillType.WINDING);
            if (outline != null) {
                for (int i = 1; i < outline.points.length; i++) {
                    float[] a = outline.points[i - 1], b = outline.points[i];
                    if (a == null || b == null) continue;
                    courseSegment(centerline, a[TrackOutline.X], a[TrackOutline.Z], b[TrackOutline.X], b[TrackOutline.Z]);
                    if (layout != null) continue;
                    outlineEdge(a, b, TrackOutline.LEFT_X, TrackOutline.LEFT_Z);
                    outlineEdge(a, b, TrackOutline.RIGHT_X, TrackOutline.RIGHT_Z);
                    roadStrip(a[TrackOutline.LEFT_X], a[TrackOutline.LEFT_Z], a[TrackOutline.RIGHT_X], a[TrackOutline.RIGHT_Z],
                            b[TrackOutline.LEFT_X], b[TrackOutline.LEFT_Z], b[TrackOutline.RIGHT_X], b[TrackOutline.RIGHT_Z]);
                }
            }
            if (layout != null) {
                TrackLayout.Section[] sections = layout.sections;
                for (int i = layout.closed ? 0 : 1; i < sections.length; i++) {
                    TrackLayout.Section a = sections[i == 0 ? sections.length - 1 : i - 1], b = sections[i];
                    if (a == null || !a.connects(b)) continue;
                    courseSegment(edges, a.left.x, a.left.z, b.left.x, b.left.z);
                    courseSegment(edges, a.right.x, a.right.z, b.right.x, b.right.z);
                    roadStrip(a.left.x, a.left.z, a.right.x, a.right.z, b.left.x, b.left.z, b.right.x, b.right.z);
                    if (outline == null) {
                        courseSegment(centerline, (a.left.x + a.right.x) / 2, (a.left.z + a.right.z) / 2,
                                (b.left.x + b.right.x) / 2, (b.left.z + b.right.z) / 2);
                    }
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ROAD);
            canvas.drawPath(surface, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density);
            paint.setColor(0xff737a80);
            canvas.drawPath(centerline, paint);
            paint.setColor(ROAD_EDGE);
            canvas.drawPath(edges, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void roadStrip(float alx, float alz, float arx, float arz, float blx, float blz, float brx, float brz) {
            if (!(Math.hypot(blx - alx, blz - alz) < 24 && Math.hypot(brx - arx, brz - arz) < 24)) return;
            float ax = x(alx), ay = y(alz), bx = x(blx), by = y(blz);
            float cx = x(brx), cy = y(brz), dx = x(arx), dy = y(arz);
            if (!segmentVisible(Math.min(Math.min(ax, bx), Math.min(cx, dx)), Math.min(Math.min(ay, by), Math.min(cy, dy)),
                    Math.max(Math.max(ax, bx), Math.max(cx, dx)), Math.max(Math.max(ay, by), Math.max(cy, dy)))) return;
            surface.moveTo(ax, ay);
            surface.lineTo(bx, by);
            surface.lineTo(cx, cy);
            surface.lineTo(dx, dy);
            surface.close();
        }

        private void outlineEdge(float[] a, float[] b, int x, int z) {
            if (Math.hypot(b[x] - a[x], b[z] - a[z]) <= 12) courseSegment(edges, a[x], a[z], b[x], b[z]);
        }

        private void courseSegment(Path target, float x0, float z0, float x1, float z1) {
            float ax = x(x0), ay = y(z0), bx = x(x1), by = y(z1);
            if (!segmentVisible(ax, ay, bx, by)) return;
            target.moveTo(ax, ay);
            target.lineTo(bx, by);
        }

        private void drawKerbs(Canvas canvas) {
            LapLog log = review.main;
            paint.setColor(KERB_COLOR);
            paint.setStrokeWidth(1.4f * density);
            for (int i = 1; i < log.values.length; i++) {
                float[] a = log.values[i - 1], b = log.values[i];
                int contact = LapLog.kerbs(b);
                if (contact == 0 || log.hasGap(i - 1, i)) continue;
                float dx = b[LapLog.X] - a[LapLog.X], dz = b[LapLog.Z] - a[LapLog.Z];
                float step = (float) Math.hypot(dx, dz);
                if (!(step > .1f && step < 30)) continue;
                float nx = -.9f * dz / step, nz = .9f * dx / step;
                int previous = LapLog.kerbs(a);
                if ((contact & 5) != 0) kerbMark(canvas, a, b, nx, nz, (previous & 5) != 0);
                if ((contact & 10) != 0) kerbMark(canvas, a, b, -nx, -nz, (previous & 10) != 0);
            }
        }

        private void kerbMark(Canvas c, float[] a, float[] b, float dx, float dz, boolean continuous) {
            float ax = x(a[LapLog.X] + dx), ay = y(a[LapLog.Z] + dz);
            float bx = x(b[LapLog.X] + dx), by = y(b[LapLog.Z] + dz);
            if (!segmentVisible(ax, ay, bx, by)) return;
            if (continuous) c.drawLine(ax, ay, bx, by, paint);
            else c.drawCircle(bx, by, 1.8f * density, paint);
        }

        private void route(Canvas c, LapLog lap, boolean reference) {
            boolean joined = false;
            if (reference) referencePath.rewind();
            else pedalPaths.reset();
            for (int i = 1; i < lap.values.length; i++) {
                float[] a = lap.values[i - 1], b = lap.values[i];
                if (!Float.isFinite(a[LapLog.X]) || !Float.isFinite(a[LapLog.Z])
                        || !Float.isFinite(b[LapLog.X]) || !Float.isFinite(b[LapLog.Z])
                        || lap.hasGap(i - 1, i)) {
                    joined = false;
                    if (!reference) pedalPaths.gap();
                    continue;
                }
                float ax = x(a), ay = y(a), bx = x(b), by = y(b);
                if (!segmentVisible(ax, ay, bx, by)) {
                    joined = false;
                    if (!reference) pedalPaths.gap();
                    continue;
                }
                if (reference) {
                    if (!joined) referencePath.moveTo(ax, ay);
                    referencePath.lineTo(bx, by);
                    joined = true;
                } else {
                    pedalPaths.add(LapLog.pedal(b), ax, ay, bx, by);
                }
            }
            if (reference) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(COMPARISON);
                paint.setStrokeWidth(4 * density);
                paint.setPathEffect(comparisonDash);
                c.drawPath(referencePath, paint);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
            } else {
                pedalPaths.draw(c, paint, (review.route.zoomed() ? 1.65f : 2f) * density, review.reference != null);
                paint.setColor(WARM);
                float lastX = -1000, lastY = -1000;
                for (float[] row : lap.values) {
                    if (!(row[SLIP] > 1 || row[SLIP + 1] > 1 || row[SLIP + 2] > 1 || row[SLIP + 3] > 1)) continue;
                    float px = x(row), py = y(row);
                    if (!Float.isFinite(px) || !Float.isFinite(py) || !segmentVisible(px, py, px, py)
                            || Math.hypot(px - lastX, py - lastY) < 9 * density) continue;
                    c.drawCircle(px, py, 1.65f * density, paint);
                    lastX = px;
                    lastY = py;
                }
            }
        }

        private void updateProjection() {
            float padding = 8 * density;
            fitScale = Math.min((getWidth() - padding * 2) / Math.max(1, maxX - minX),
                    (getHeight() - padding * 2) / Math.max(1, maxZ - minZ));
            scale = fitScale * review.route.zoom;
            if (review.following && review.playback.positionAvailable()) {
                centerX = review.playback.x;
                centerZ = review.playback.z;
            } else if (review.route.zoomed()) {
                centerX = LapViewport.clamp(review.route.centerX, minX, maxX);
                centerZ = LapViewport.clamp(review.route.centerZ, minZ, maxZ);
            } else {
                centerX = (minX + maxX) / 2;
                centerZ = (minZ + maxZ) / 2;
            }
        }

        private boolean segmentVisible(float ax, float ay, float bx, float by) {
            float margin = 6 * density;
            return Math.max(ax, bx) >= -margin && Math.min(ax, bx) <= getWidth() + margin
                    && Math.max(ay, by) >= -margin && Math.min(ay, by) <= getHeight() + margin;
        }

        @Override boolean canDrag(float dx, float dy) {
            return review.route.zoomed() && !review.following;
        }

        @Override boolean captureOnDown() {
            return hasRoute();
        }

        @Override void drag(float x, float y, float dx, float dy) {
            zoom(1, x - dx, y - dy, x, y);
        }

        @Override void zoom(float factor, float oldX, float oldY, float x, float y) {
            if (!hasRoute() || getWidth() <= 16 * density || getHeight() <= 16 * density) return;
            updateProjection();
            float next = LapViewport.clamp(review.route.zoom * factor, 1, LapViewport.MAX_ZOOM);
            float nextScale = next * fitScale;
            float halfWidth = getWidth() / 2f, halfHeight = getHeight() / 2f;
            review.route.centerX = centerX + (oldX - halfWidth) / scale - (x - halfWidth) / nextScale;
            review.route.centerZ = centerZ - (oldY - halfHeight) / scale + (y - halfHeight) / nextScale;
            review.route.zoom = next;
            redraw.run();
        }

        boolean hasRoute() {
            return maxX - minX > 1 || maxZ - minZ > 1;
        }

        void followVehicle() {
            updateProjection();
            if (fitScale > 0 && !review.route.zoomed()) {
                review.route.zoom = LapViewport.clamp(Math.min(getWidth(), getHeight()) / (280 * fitScale), 1,
                        LapViewport.MAX_ZOOM);
            }
            redraw.run();
        }

        void focusAtCursor() {
            if (!hasRoute()) return;
            updateProjection();
            if (!(fitScale > 0)) return;
            float[] point = review.main.values[review.index];
            if (!Float.isFinite(point[LapLog.X]) || !Float.isFinite(point[LapLog.Z])) return;
            review.route.zoom = LapViewport.clamp(Math.min(getWidth(), getHeight()) / (90 * fitScale), 1, LapViewport.MAX_ZOOM);
            review.route.centerX = point[LapLog.X];
            review.route.centerZ = point[LapLog.Z];
            redraw.run();
        }

        void zoomBy(double factor) {
            float halfWidth = getWidth() / 2f, halfHeight = getHeight() / 2f;
            float anchorX = halfWidth, anchorY = halfHeight;
            if (factor > 1 && hasRoute()) {
                updateProjection();
                float[] point = review.main.values[review.index];
                float px = x(point), py = y(point);
                if (px >= 0 && px <= getWidth() && py >= 0 && py <= getHeight()) {
                    anchorX = px;
                    anchorY = py;
                }
            }
            zoom((float) factor, anchorX, anchorY, halfWidth, halfHeight);
        }

        void reveal(int index) {
            if (!review.route.zoomed() || !hasRoute()) return;
            updateProjection();
            float[] row = review.main.values[index];
            float px = x(row), py = y(row);
            if (Float.isFinite(px) && Float.isFinite(py) && !segmentVisible(px, py, px, py)) {
                review.route.centerX = row[LapLog.X];
                review.route.centerZ = row[LapLog.Z];
            }
        }

        @Override void tap(float x, float y) {
            if (!hasRoute()) return;
            updateProjection();
            int nearest = -1;
            float distance = 24 * density;
            for (int i = 0; i < review.main.values.length; i++) {
                float[] row = review.main.values[i];
                float error = (float) Math.hypot(x(row) - x, y(row) - y);
                if (error < distance) {
                    distance = error;
                    nearest = i;
                }
            }
            if (nearest >= 0) seek.accept(nearest);
        }

        private float x(float[] value) { return x(value[LapLog.X]); }
        private float y(float[] value) { return y(value[LapLog.Z]); }
        private float x(float world) { return getWidth() / 2f + (world - centerX) * scale; }
        private float y(float world) { return getHeight() / 2f + (centerZ - world) * scale; }
    }
}
