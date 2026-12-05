package io.pitwall.fmtelemetry;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.View;

final class Graphics {
    static int BACKGROUND, PANEL, BORDER, INSET, TEXT, MUTED, ACCENT;
    static final int COOL = 0xff74bdff;
    static final int WARM = 0xffffb86b;
    static final int HOT = 0xffff846e;
    static final int BRAKE = 0xffff626e;
    static final int COMPARISON = 0xff55e5ff;
    static final int COMPARISON_MAIN = 0xffffde76;

    enum Palette {
        GREEN("荧光绿", 0xff101412, 0xff1a201d, 0xff313a34, 0xff111714, 0xfff3f5ee, 0xffa6b2a8, 0xffcdfa71),
        BLUE("冰川蓝", 0xff0e1420, 0xff1b283a, 0xff364960, 0xff121b2a, 0xffedf5ff, 0xffa7bace, 0xff83ceff),
        AMBER("琥珀金", 0xff17120f, 0xff2a211a, 0xff493b2d, 0xff1d1612, 0xfffff4e8, 0xffc5b3a1, 0xffffc66c),
        PURPLE("暮光紫", 0xff140f1c, 0xff251d33, 0xff423354, 0xff1b1426, 0xfff6efff, 0xffc0afcf, 0xffdab1ff),
        GRAPHITE("石墨白", 0xff121416, 0xff202326, 0xff3b4046, 0xff181b1e, 0xfff1f4f6, 0xffb6bec5, 0xffffa64f);

        final String label;
        final int background, panel, border, inset, text, muted, accent;

        Palette(String label, int background, int panel, int border, int inset, int text, int muted, int accent) {
            this.label = label;
            this.background = background;
            this.panel = panel;
            this.border = border;
            this.inset = inset;
            this.text = text;
            this.muted = muted;
            this.accent = accent;
        }

        static Palette named(String name) {
            for (Palette value : values()) if (value.name().equals(name)) return value;
            return GREEN;
        }
    }

    static { usePalette(Palette.GREEN); }

    static void usePalette(Palette palette) {
        BACKGROUND = palette.background;
        PANEL = palette.panel;
        BORDER = palette.border;
        INSET = palette.inset;
        TEXT = palette.text;
        MUTED = palette.muted;
        ACCENT = palette.accent;
    }

    static float unit(float value) {
        return Float.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
    }

    static int tireColor(float celsius) {
        if (!Float.isFinite(celsius)) return MUTED;
        int displayedTemperature = Math.round(celsius);
        if (displayedTemperature < 75) return COOL;
        if (displayedTemperature < 100) return WARM;
        return HOT;
    }

    static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float level;
        private int color;

        Bar(Context context, int color) {
            super(context);
            this.color = color;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(float value, int tint) {
            float next = unit(value);
            if (level == next && color == tint) return;
            level = next;
            color = tint;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float radius = getHeight() / 2f;
            paint.setColor(BORDER);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
            if (level == 0) return;
            paint.setColor(color);
            canvas.drawRoundRect(0, 0, getWidth() * level, getHeight(), radius, radius, paint);
        }
    }

    static final class ShiftLights extends View {
        private static final float[] THRESHOLDS = {.55f, .61f, .67f, .73f, .79f, .83f, .87f, .90f, .93f, .96f};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lit;

        ShiftLights(Context context) {
            super(context);
            setContentDescription("换挡指示灯");
        }

        void set(Telemetry frame) {
            float fraction = frame != null && frame.maxRpm > 0 ? frame.rpm / frame.maxRpm : 0;
            int next = 0;
            while (next < THRESHOLDS.length && fraction >= THRESHOLDS[next]) next++;
            if (lit != next) {
                lit = next;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float gap = Math.min(getWidth() * .015f, getHeight() * .33f);
            float width = (getWidth() - gap * (THRESHOLDS.length - 1)) / THRESHOLDS.length;
            float top = getHeight() * .18f, bottom = getHeight() - top;
            float radius = Math.min(width, bottom - top) / 4;
            for (int i = 0; i < THRESHOLDS.length; i++) {
                int color = i < 5 ? ACCENT : i < 8 ? WARM : BRAKE;
                paint.setColor(i < lit ? color : BORDER);
                float left = i * (width + gap);
                canvas.drawRoundRect(left, top, left + width, bottom, radius, radius, paint);
            }
        }
    }

    static final class SlipGlow extends View {
        private static final long PULSE_PERIOD_MS = 480;
        private static final long FLASH_MS = 140;
        private final Paint paint = new Paint();
        private final int[] colors = {0xffffd333, 0x7affcd36, 0x00ffcd36};
        private final float[] stops = {0, .36f, 1};
        private Shader left, top, right, bottom;
        private float band;
        private boolean active;
        private long started;

        SlipGlow(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setActive(boolean next) {
            if (active == next) return;
            active = next;
            if (next) started = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            band = Math.min(14 * getResources().getDisplayMetrics().density,
                    Math.min(width, height) / 2f);
            if (band <= 0) return;
            left = new LinearGradient(0, 0, band, 0, colors, stops, Shader.TileMode.CLAMP);
            top = new LinearGradient(0, 0, 0, band, colors, stops, Shader.TileMode.CLAMP);
            right = new LinearGradient(width, 0, width - band, 0, colors, stops, Shader.TileMode.CLAMP);
            bottom = new LinearGradient(0, height, 0, height - band, colors, stops, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!active || band <= 0) return;
            long phase = (SystemClock.uptimeMillis() - started) % PULSE_PERIOD_MS;
            paint.setAlpha(Math.round(83 + 172 * Math.max(0, 1 - phase / (float) FLASH_MS)));
            int width = getWidth();
            int height = getHeight();
            paint.setShader(left);
            canvas.drawRect(0, 0, band, height, paint);
            paint.setShader(top);
            canvas.drawRect(0, 0, width, band, paint);
            paint.setShader(right);
            canvas.drawRect(width - band, 0, width, height, paint);
            paint.setShader(bottom);
            canvas.drawRect(0, height - band, width, height, paint);
            postInvalidateOnAnimation();
        }
    }

    static final class ForcePlot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean borderless;
        private DriveState.Point[] trace = new DriveState.Point[0];
        private float lateral = Float.NaN, longitudinal = Float.NaN;
        private long traceTime;

        ForcePlot(Context context, boolean borderless) {
            super(context);
            this.borderless = borderless;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(DriveState.Snapshot sample) {
            trace = sample.trace;
            traceTime = sample.traceTime;
            lateral = sample.frame == null ? Float.NaN : sample.frame.lateral;
            longitudinal = sample.frame == null ? Float.NaN : sample.frame.longitudinal;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float density = getResources().getDisplayMetrics().density;
            float centerX = getWidth() / 2f;
            float centerY = getHeight() / 2f;
            float radius = Math.min(centerX - 34 * density, centerY - 23 * density);
            if (radius <= 0) return;
            float scale = 2;
            for (DriveState.Point point : trace) {
                float magnitude = (float) Math.hypot(point.x, point.y);
                scale = Math.max(scale, (float) Math.ceil(magnitude));
            }
            if (Float.isFinite(lateral) && Float.isFinite(longitudinal)) {
                scale = Math.max(scale, (float) Math.ceil(Math.hypot(lateral, longitudinal)));
            }
            float pixelsPerG = radius / scale;

            if (!borderless) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(INSET);
                canvas.drawCircle(centerX, centerY, radius, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density);
            paint.setColor(BORDER);
            for (int ring = 1; ring <= 4; ring++) {
                canvas.drawCircle(centerX, centerY, radius * ring / 4, paint);
            }
            canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
            canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(MUTED);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextSize(11 * density);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("制动", centerX, centerY - radius - 7 * density, paint);
            canvas.drawText("加速", centerX, centerY + radius + 16 * density, paint);
            String mark = (int) scale + "G";
            canvas.drawText("−" + mark, centerX - radius - 16 * density, centerY + 4 * density, paint);
            canvas.drawText("+" + mark, centerX + radius + 16 * density, centerY + 4 * density, paint);

            for (DriveState.Point point : trace) {
                float alpha = unit(1 - (traceTime - point.when) / (float) DriveState.TRACE_DURATION_MS);
                paint.setColor(ACCENT);
                paint.setAlpha(Math.round(185 * alpha));
                canvas.drawCircle(centerX + point.x * pixelsPerG,
                        centerY - point.y * pixelsPerG, 2.8f * density, paint);
            }
            if (Float.isFinite(lateral) && Float.isFinite(longitudinal)) {
                float x = centerX + lateral * pixelsPerG;
                float y = centerY - longitudinal * pixelsPerG;
                paint.setColor(ACCENT);
                paint.setAlpha(51);
                canvas.drawCircle(x, y, 11 * density, paint);
                paint.setColor(ACCENT);
                canvas.drawCircle(x, y, 5.5f * density, paint);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(x, y, 2.5f * density, paint);
            }
        }
    }

    static final class CarMap extends View {
        private static final int MAP_WIDTH = 112;
        private static final int MAP_HEIGHT = 244;
        private static final int FRONT_AXLE = 76;
        private static final int REAR_AXLE = 181;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Drawable car;
        private CarImages.Source imageSource;
        private int shownCar = Integer.MIN_VALUE;
        private final int[] colors = {MUTED, MUTED, MUTED, MUTED};

        CarMap(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private void loadCar(int ordinal) {
            if (shownCar == ordinal) return;
            shownCar = ordinal;
            CarImages.Photo photo = CarImages.load(getContext(), ordinal);
            imageSource = photo.source;
            car = photo.image == null ? getContext().getDrawable(R.drawable.su7_ultra_photo)
                    : new BitmapDrawable(getResources(), photo.image);
            car.setFilterBitmap(true);
            float photoScale = Math.min(84f / car.getIntrinsicWidth(), 196f / car.getIntrinsicHeight());
            int photoWidth = Math.round(car.getIntrinsicWidth() * photoScale);
            int photoHeight = Math.round(car.getIntrinsicHeight() * photoScale);
            int left = (MAP_WIDTH - photoWidth) / 2;
            int top = (MAP_HEIGHT - photoHeight) / 2 + 5;
            car.setBounds(left, top, left + photoWidth, top + photoHeight);
            invalidate();
        }

        CarImages.Source set(Telemetry frame, boolean temperature) {
            loadCar(frame == null || frame.car < 0 ? CarImages.DEFAULT : frame.car);
            boolean changed = false;
            for (int wheel = 0; wheel < 4; wheel++) {
                int color = frame != null && temperature
                        ? tireColor(frame.wheels[wheel].temperature) : MUTED;
                changed |= color != colors[wheel];
                colors[wheel] = color;
            }
            if (changed) invalidate();
            return imageSource;
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth() / (float) MAP_WIDTH, getHeight() / (float) MAP_HEIGHT);
            if (scale <= 0) return;
            canvas.save();
            canvas.translate((getWidth() - MAP_WIDTH * scale) / 2,
                    (getHeight() - MAP_HEIGHT * scale) / 2);
            canvas.scale(scale, scale);
            paint.setColor(ACCENT);
            paint.setStrokeWidth(2.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(56, 6, 56, 20, paint);
            canvas.drawLine(50, 12, 56, 6, paint);
            canvas.drawLine(62, 12, 56, 6, paint);

            paint.setColor(BORDER);
            canvas.drawRect(12, FRONT_AXLE - 2, 100, FRONT_AXLE + 2, paint);
            canvas.drawRect(12, REAR_AXLE - 2, 100, REAR_AXLE + 2, paint);
            if (car != null) car.draw(canvas);

            // Telemetry and the cards share the same FL, FR, RL, RR ordering.
            for (int wheel = 0; wheel < 4; wheel++) {
                int x = wheel % 2 == 0 ? 3 : 96;
                int axle = wheel < 2 ? FRONT_AXLE : REAR_AXLE;
                paint.setColor(colors[wheel]);
                canvas.drawRoundRect(x, axle - 18, x + 13, axle + 18, 3, 3, paint);
                paint.setColor((BACKGROUND & 0x00ffffff) | 0x8c000000);
                for (int groove = -10; groove <= 10; groove += 10) {
                    canvas.drawRect(x + 3, axle + groove, x + 10, axle + groove + 1.6f, paint);
                }
            }
            canvas.restore();
        }
    }
}
