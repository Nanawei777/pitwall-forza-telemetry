package io.pitwall.fmtelemetry;

final class LapViewport {
    static final float MAX_ZOOM = 64;

    static final class Curve {
        private final float end, minimum;
        float start, span;

        Curve(float end, boolean distance) {
            this.end = end;
            minimum = Math.min(end, Math.max(end / MAX_ZOOM, distance ? 20 : 1));
            reset();
        }

        void scale(float factor, float from, float to) {
            float anchor = at(from);
            span = clamp(span / factor, minimum, end);
            moveTo(anchor - to * span);
        }

        void pan(float fraction) {
            moveTo(start - fraction * span);
        }

        void reveal(float point) {
            if (point < start || point > start + span) moveTo(point - span / 2);
        }

        void reset() {
            span = end;
            start = 0;
        }

        float at(float fraction) {
            return start + fraction * span;
        }

        float fraction(float point) {
            return (point - start) / span;
        }

        boolean zoomed() {
            return span < end;
        }

        private void moveTo(float value) {
            start = clamp(value, 0, end - span);
        }
    }

    static final class Route {
        float zoom = 1;
        float centerX, centerZ;
        boolean positioned;

        void position(float x, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(z)) return;
            centerX = x;
            centerZ = z;
            positioned = true;
        }

        void reset() {
            zoom = 1;
            positioned = false;
        }

        boolean zoomed() {
            return zoom > 1;
        }
    }

    static float clamp(float value, float min, float max) {
        return Math.min(max, Math.max(min, value));
    }
}
