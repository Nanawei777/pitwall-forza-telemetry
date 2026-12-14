package io.pitwall.fmtelemetry;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class LapLog {
    static final int TIME = 0, X = 1, Y = 2, Z = 3, DISTANCE = 4, SPEED = 5, RPM = 6,
            GEAR = 7, THROTTLE = 8, BRAKE = 9, STEER = 10, LATERAL = 11, LONGITUDINAL = 12,
            TOTAL_G = 13, TEMP = 14, TREAD = 18, SLIP = 22, KERBS = 27;
    private static final int PAUSE_LINK = 26, FIELDS = 32, VERSION = 4, MAX_SAMPLES = 14000;
    private static final float GAP_SECONDS = .8f;
    static final float PEDAL_THRESHOLD = 2f;
    final float[][] values;
    final float[] meters;
    final boolean complete;

    enum Pedal { THROTTLE, COAST, BRAKE }

    static Pedal pedal(float[] sample) {
        if (sample[BRAKE] >= PEDAL_THRESHOLD) return Pedal.BRAKE;
        return sample[THROTTLE] >= PEDAL_THRESHOLD ? Pedal.THROTTLE : Pedal.COAST;
    }

    static int kerbs(float[] sample) {
        return sample.length > KERBS ? (int) sample[KERBS] : 0;
    }

    LapLog(float[][] values, boolean complete) {
        this.values = values;
        this.complete = complete;
        meters = new float[values.length];
        for (int i = 1; i < values.length; i++) {
            float[] a = values[i - 1], b = values[i];
            float step = b[DISTANCE] - a[DISTANCE];
            if (!Float.isFinite(step) || step <= 0) {
                step = (float) Math.hypot(b[X] - a[X], b[Z] - a[Z]);
            }
            if ((!Float.isFinite(step) || step <= 0) && b[PAUSE_LINK] == 0) {
                step = (b[TIME] - a[TIME]) * (a[SPEED] + b[SPEED]) / 7.2f;
            }
            meters[i] = meters[i - 1] + (Float.isFinite(step) ? Math.max(0, step) : 0);
        }
    }

    float length() {
        return meters[meters.length - 1];
    }

    float[] startPosition(float duration) {
        if (!complete || values.length < 2 || !Float.isFinite(duration)) return null;
        float[] first = values[0], last = values[values.length - 1];
        float afterLine = first[TIME], beforeLine = duration - last[TIME];
        float seam = (float) Math.hypot(first[X] - last[X], first[Z] - last[Z]);
        if (!Float.isFinite(seam) || seam > 45 || !(afterLine >= 0 && afterLine <= .5f)
                || !(beforeLine >= -.05f && beforeLine <= .5f)) return null;
        return timingLine(first, last, afterLine, beforeLine);
    }

    float[] alignmentStart(float duration) {
        if (values.length < 30 || !Float.isFinite(duration) || duration <= 0) return null;
        float[] first = values[0], last = values[values.length - 1];
        float afterLine = first[TIME], beforeLine = duration - last[TIME];
        double seamLimit = Math.max(45, Math.min(150, 20 + 75 * (afterLine + Math.max(0, beforeLine))));
        if (!(afterLine >= 0 && afterLine <= 1.25f && beforeLine >= -.125f && beforeLine <= 1.5f)
                || !(Math.hypot(last[X] - first[X], last[Z] - first[Z]) <= seamLimit)) return null;
        float missingTime = 0;
        for (int i = 1; i < values.length; i++) {
            float[] a = values[i - 1], b = values[i];
            float elapsed = b[TIME] - a[TIME];
            double step = Math.hypot(b[X] - a[X], b[Z] - a[Z]);
            if (!(elapsed > 0 && Float.isFinite(elapsed) && step <= Math.max(55, 125 * elapsed))) return null;
            if (gap(a, b) && step > 5) {
                if (elapsed > 2 || step > 45) return null;
                missingTime += elapsed;
                if (missingTime > 4) return null;
            }
        }
        return timingLine(first, last, afterLine, beforeLine);
    }

    private static float[] timingLine(float[] first, float[] last, float afterLine, float beforeLine) {
        beforeLine = Math.max(0, beforeLine);
        float span = beforeLine + afterLine;
        float fraction = span > 0 ? beforeLine / span : 1;
        return new float[]{last[X] + (first[X] - last[X]) * fraction,
                last[Z] + (first[Z] - last[Z]) * fraction};
    }

    private static boolean gap(float[] from, float[] to) {
        return to[PAUSE_LINK] == 0 && to[TIME] - from[TIME] > GAP_SECONDS;
    }

    boolean hasGap(int from, int to) {
        for (int i = from + 1; i <= to; i++) {
            if (gap(values[i - 1], values[i])) return true;
        }
        return false;
    }

    static int nearest(float[] axis, float value) {
        int index = after(axis, value);
        return index > 0 && value - axis[index - 1] <= axis[index] - value ? index - 1 : index;
    }

    static int after(float[] axis, float value) {
        int lo = 0, hi = axis.length - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (axis[mid] < value) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    static int upperBound(float[] axis, float value) {
        int lo = 0, hi = axis.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (axis[mid] <= value) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    float timeAt(float[] axis, float distance) {
        int end = after(axis, distance);
        if (end == 0 || axis[end] == axis[end - 1]) return values[end][TIME];
        float part = Math.max(0, Math.min(1, (distance - axis[end - 1]) / (axis[end] - axis[end - 1])));
        return values[end - 1][TIME] + part * (values[end][TIME] - values[end - 1][TIME]);
    }

    /**
     * Match the comparison lap to the selected lap's actual X/Z trajectory.
     * The search stays near equivalent lap progress to disambiguate nearby
     * parts of the circuit, and the resulting distance always moves forwards.
     */
    float[] align(LapLog comparison) {
        float[] aligned = new float[comparison.values.length];
        int stride = Math.max(1, values.length / 600);
        int reference = 0;
        float span = length() * .09f + 12;
        int projected = 0;
        for (int i = 1; i < aligned.length; i++) {
            float[] sample = comparison.values[i];
            float estimated = comparison.meters[i] * length() / Math.max(1, comparison.length());
            float minimum = Math.max(aligned[i - 1], estimated - span);
            while (reference + stride < values.length - 1 && meters[reference + stride] < minimum) {
                reference += stride;
            }
            float pick = Math.max(minimum, estimated);
            float closest = Float.POSITIVE_INFINITY;
            for (int j = reference; j < values.length - 1 && meters[j] <= estimated + span; j += stride) {
                int end = Math.min(values.length - 1, j + stride);
                float[] a = values[j], b = values[end];
                float dx = b[X] - a[X], dz = b[Z] - a[Z];
                float size = dx * dx + dz * dz;
                if (!(size > .01f)) continue;
                float rx = sample[X] - a[X], rz = sample[Z] - a[Z];
                float t = Math.max(0, Math.min(1, (rx * dx + rz * dz) / size));
                float errorX = rx - dx * t, errorZ = rz - dz * t;
                float error = errorX * errorX + errorZ * errorZ;
                float position = meters[j] + t * (meters[end] - meters[j]);
                if (position >= minimum && error < closest && error <= 1600) {
                    closest = error;
                    pick = position;
                }
            }
            if (Float.isFinite(closest)) projected++;
            aligned[i] = Math.min(length(), Math.max(aligned[i - 1], pick));
        }
        if (projected < Math.max(1, aligned.length / 2)) return null;
        aligned[aligned.length - 1] = length();
        return aligned;
    }

    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(bytes))) {
            data.writeInt(VERSION);
            data.writeInt(values.length);
            for (float[] sample : values) {
                for (int i = 0; i < FIELDS; i++) data.writeFloat(i < sample.length ? sample[i] : i>=28?Float.NaN:0);
            }
        }
        return bytes.toByteArray();
    }

    static LapLog decode(byte[] bytes, boolean complete) throws IOException {
        try (DataInputStream data = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            int version = data.readInt();
            if (version < 1 || version > VERSION) throw new IOException("Unknown lap log version");
            int fields = version == 1 ? PAUSE_LINK : version == 2 ? KERBS : version == 3 ? 28 : FIELDS;
            int count = data.readInt();
            if (count < 2 || count > MAX_SAMPLES) throw new IOException("Invalid lap sample count");
            float[][] samples = new float[count][FIELDS];
            for (float[] sample : samples) {
                java.util.Arrays.fill(sample,28,FIELDS,Float.NaN);
                for (int i = 0; i < fields; i++) sample[i] = data.readFloat();
            }
            // Read through the gzip trailer so a truncated cache cannot look complete.
            if (data.read() != -1) throw new IOException("Unexpected data after lap samples");
            return new LapLog(samples, complete);
        }
    }

    private static float[] sample(Telemetry frame) {
        float[] values = new float[FIELDS];
        values[TIME] = frame.currentLap;
        values[X] = frame.positionX;
        values[Y] = frame.positionY;
        values[Z] = frame.positionZ;
        values[DISTANCE] = frame.distance;
        values[SPEED] = frame.speed;
        values[RPM] = frame.rpm;
        values[GEAR] = frame.gear == 255 ? 0 : frame.gear == 0 ? -1 : frame.gear;
        values[THROTTLE] = frame.throttle * 100 / 255f;
        values[BRAKE] = frame.brake * 100 / 255f;
        values[STEER] = frame.steering * 100 / (frame.steering < 0 ? 128f : 127f);
        values[LATERAL] = frame.lateral;
        values[LONGITUDINAL] = frame.longitudinal;
        values[TOTAL_G] = frame.totalG();
        int kerbs = 0;
        for (int i = 0; i < frame.wheels.length; i++) {
            values[TEMP + i] = frame.wheels[i].temperature;
            float left = frame.wheels[i].treadRemaining();
            values[TREAD + i] = Float.isFinite(left) ? 100 * Math.max(0, Math.min(1, left)) : Float.NaN;
            values[28+i]=Float.isFinite(frame.wheels[i].suspension)?frame.wheels[i].suspension*100:Float.NaN;
            values[SLIP + i] = Math.abs(frame.wheels[i].slip);
            if (frame.wheels[i].onKerb) kerbs |= 1 << i;
        }
        values[KERBS] = kerbs;
        return values;
    }

    static final class Recorder {
        private Telemetry previous;
        private List<float[]> current = new ArrayList<>();
        private List<float[]> pending;
        private int pendingBoundary = -1;
        private float interval = .049f;

        void reset() {
            previous = null;
            current.clear();
            pending = null;
            pendingBoundary = -1;
            interval = .049f;
        }

        void rewind(Telemetry frame, LapLog restored) {
            if (previous == null || frame.lap != previous.lap) {
                if (pending != null && pendingBoundary == frame.lap + 1) {
                    current = pending;
                } else {
                    current = new ArrayList<>();
                    if (restored != null) {
                        for (float[] sample : restored.values) current.add(sample);
                    }
                }
                pending = null;
                pendingBoundary = -1;
                interval = .049f;
            }
            int end = current.size();
            while (end > 0 && current.get(end - 1)[TIME] >= frame.currentLap) end--;
            current.subList(end, current.size()).clear();
            previous = frame;
            append(frame, true, false);
        }

        LapLog accept(Telemetry frame, LapTracker.Lap finished) {
            return accept(frame, finished, false);
        }

        LapLog accept(Telemetry frame, LapTracker.Lap finished, boolean afterPause) {
            if (!frame.racing || !Float.isFinite(frame.currentLap) || frame.currentLap < 0) return null;
            boolean join = false;
            if (previous != null) {
                if (frame.car != previous.car || frame.track != previous.track || frame.lap < previous.lap
                        || frame.lap > previous.lap + 1) {
                    reset();
                } else if (frame.lap > previous.lap) {
                    append(previous, true, false);
                    pending = current;
                    pendingBoundary = frame.lap;
                    current = new ArrayList<>();
                    interval = .049f;
                } else if (frame.currentLap + 1.5f < previous.currentLap && frame.raceTime >= previous.raceTime) {
                    // Counter advanced first. Drop stale old-clock samples from the new lap.
                    // Actual rewinds already trimmed the log via rewind() before accept().
                    current.clear();
                } else if (afterPause && frame.currentLap - previous.currentLap > GAP_SECONDS
                        && Math.hypot(frame.positionX - previous.positionX,
                                frame.positionZ - previous.positionZ) <= 5
                        && Math.abs(frame.distance - previous.distance) <= 5) {
                    // A jump in the timer at the same road position is a pause seam.
                    append(previous, true, false);
                    join = true;
                }
            }
            previous = frame;
            append(frame, join, join);
            return completed(finished);
        }

        LapLog completed(LapTracker.Lap finished) {
            if (finished == null) return null;
            List<float[]> log;
            if (pending != null && pendingBoundary == finished.number) {
                log = pending;
                pending = null;
            } else if (previous != null && previous.lap + 1 == finished.number) {
                // At the flag, the last useful sample can still carry the old lap number.
                append(previous, true, false);
                float end = finished.milliseconds / 1000f + .1f;
                int count = current.size();
                while (count > 0 && current.get(count - 1)[TIME] > end) count--;
                log = current.subList(0, count);
            } else {
                return null;
            }
            if (log.size() < 2) return null;

            float duration = finished.milliseconds / 1000f;
            boolean full = log.get(0)[TIME] < 1 && Math.abs(duration - log.get(log.size() - 1)[TIME]) < 1.5f;
            for (int i = 0; full && i < log.size(); i++) {
                float[] sample = log.get(i);
                full = Float.isFinite(sample[X]) && Float.isFinite(sample[Z])
                        && (i == 0 || !gap(log.get(i - 1), sample));
            }
            return new LapLog(log.toArray(new float[0][]), full);
        }

        private void append(Telemetry frame, boolean force, boolean pauseLink) {
            if (!current.isEmpty()) {
                float age = frame.currentLap - current.get(current.size() - 1)[TIME];
                if (age <= 0 || (!force && age < interval)) return;
            }
            if (current.size() >= MAX_SAMPLES) {
                List<float[]> reduced = new ArrayList<>(MAX_SAMPLES / 2);
                for (int i = 0; i < current.size(); i++) {
                    if (i % 2 == 0 || current.get(i)[PAUSE_LINK] != 0 || (i + 1 < current.size()
                            && current.get(i + 1)[PAUSE_LINK] != 0)) reduced.add(current.get(i));
                }
                current = reduced;
                interval *= 2;
            }
            float[] value = sample(frame);
            if (pauseLink) value[PAUSE_LINK] = 1;
            current.add(value);
        }
    }
}
