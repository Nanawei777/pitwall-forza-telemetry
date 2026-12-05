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

final class TrackLayout {
    private static final int VERSION = 1, MAX_SECTIONS = 8000;
    private static final float MAX_WIDTH = 45;
    final Section[] sections;
    final boolean closed;

    private TrackLayout(Section[] sections, boolean closed) {
        this.sections = sections;
        this.closed = closed;
    }

    static final class Section {
        final Point left, right;
        final float width;

        Section(Point left, Point right) {
            this.left = left;
            this.right = right;
            width = left.distance(right);
        }

        boolean connects(Section next) {
            return next != null && left.distance(next.left) < 24 && right.distance(next.right) < 24;
        }
    }

    static final class Point {
        final float x, y, z;

        Point(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        float distance(Point other) {
            return (float) Math.hypot(x - other.x, z - other.z);
        }

        Point mix(Point other, float f) {
            return new Point(x + (other.x - x) * f, y + (other.y - y) * f, z + (other.z - z) * f);
        }

        boolean valid() {
            return Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
        }
    }

    static TrackLayout calibrate(LapLog leftLog, LapLog rightLog) {
        Edge left = new Edge(leftLog), right = new Edge(rightLog);
        if (left.closed != right.closed || Math.abs(left.length - right.length) > left.length * .24f) {
            throw new IllegalArgumentException("Boundary laps have incompatible routes");
        }
        int count = Math.min(MAX_SECTIONS, 1 + (int) Math.ceil(left.length / 4));
        Section[] sections = new Section[count];
        boolean[] positiveSide = new boolean[count];
        int positive = 0, negative = 0;
        for (int i = 0; i < count; i++) {
            float progress = i / (float) (left.closed ? count : count - 1);
            float distance = progress * left.length;
            Point origin = left.at(distance);
            Point before = left.at(distance - 3), after = left.at(distance + 3);
            float size = before.distance(after);
            if (size < .1f) continue;
            float tx = (after.x - before.x) / size, tz = (after.z - before.z) / size;
            Point other = right.crossing(origin, tx, tz, progress * right.length);
            if (other == null) continue;
            positiveSide[i] = tx * (other.z - origin.z) - tz * (other.x - origin.x) > 0;
            if (positiveSide[i]) positive++;
            else negative++;
            sections[i] = new Section(origin, other);
        }
        if (Math.max(positive, negative) < count * .75f) {
            throw new IllegalArgumentException("The boundary laps do not stay on opposite sides");
        }
        for (int i = 0; i < count; i++) {
            if (positiveSide[i] != (positive >= negative)) sections[i] = null;
        }
        int joined = 0;
        for (int i = 1; i < count; i++) {
            if (sections[i - 1] != null && sections[i - 1].connects(sections[i])) joined++;
        }
        if (joined < (count - 1) * .7f) throw new IllegalArgumentException("Boundary sections do not align continuously");
        return new TrackLayout(sections, left.closed);
    }

    float widthAt(float x, float y, float z) {
        float best = Float.POSITIVE_INFINITY;
        float width = Float.NaN;
        for (int i = closed ? 0 : 1; i < sections.length; i++) {
            Section a = sections[i == 0 ? sections.length - 1 : i - 1], b = sections[i];
            if (a == null || !a.connects(b)) continue;
            float ax = (a.left.x + a.right.x) / 2, az = (a.left.z + a.right.z) / 2;
            float dx = (b.left.x + b.right.x) / 2 - ax, dz = (b.left.z + b.right.z) / 2 - az;
            float size = dx * dx + dz * dz;
            if (size < .01f) continue;
            float f = LapViewport.clamp(((x - ax) * dx + (z - az) * dz) / size, 0, 1);
            float ex = x - ax - f * dx, ez = z - az - f * dz;
            float localWidth = a.width + (b.width - a.width) * f;
            float range = localWidth / 2 + 8;
            float horizontal = ex * ex + ez * ez;
            float ay = (a.left.y + a.right.y) / 2, by = (b.left.y + b.right.y) / 2;
            float ey = y - (ay + (by - ay) * f);
            float score = horizontal + 4 * ey * ey;
            if (horizontal <= range * range && Math.abs(ey) <= 9 && score < best) {
                best = score;
                width = localWidth;
            }
        }
        return width;
    }

    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
            output.writeInt(VERSION);
            output.writeBoolean(closed);
            output.writeInt(sections.length);
            for (Section section : sections) {
                output.writeBoolean(section != null);
                if (section == null) continue;
                for (Point point : new Point[]{section.left, section.right}) {
                    output.writeFloat(point.x);
                    output.writeFloat(point.y);
                    output.writeFloat(point.z);
                }
            }
        }
        return bytes.toByteArray();
    }

    static TrackLayout decode(byte[] bytes) throws IOException {
        try (DataInputStream input = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            if (input.readInt() != VERSION) throw new IOException("Unknown track layout version");
            boolean closed = input.readBoolean();
            int count = input.readInt();
            if (count < 2 || count > MAX_SECTIONS) throw new IOException("Invalid number of track sections");
            Section[] sections = new Section[count];
            for (int i = 0; i < count; i++) {
                if (!input.readBoolean()) continue;
                Point left = new Point(input.readFloat(), input.readFloat(), input.readFloat());
                Point right = new Point(input.readFloat(), input.readFloat(), input.readFloat());
                if (!left.valid() || !right.valid() || left.distance(right) > MAX_WIDTH) {
                    throw new IOException("Invalid boundary coordinates");
                }
                sections[i] = new Section(left, right);
            }
            if (input.read() != -1) throw new IOException("Unexpected data after track sections");
            return new TrackLayout(sections, closed);
        }
    }

    private static final class Edge {
        final Point[] points;
        final float[] distances;
        final float length;
        final boolean closed;

        Edge(LapLog log) {
            if (log == null || !log.complete) throw new IllegalArgumentException("Incomplete boundary lap");
            List<Point> positions = new ArrayList<>();
            List<Float> progress = new ArrayList<>();
            Point previous = null;
            float distance = 0;
            for (float[] sample : log.values) {
                Point point = new Point(sample[LapLog.X], sample[LapLog.Y], sample[LapLog.Z]);
                if (!point.valid()) throw new IllegalArgumentException("Boundary includes missing positions");
                float step = previous == null ? 0 : previous.distance(point);
                if (step > 45) throw new IllegalArgumentException("Boundary jumps across the map");
                if (previous != null && step < .6f) continue;
                distance += step;
                positions.add(point);
                progress.add(distance);
                previous = point;
            }
            if (distance < 35 || positions.size() < 12) throw new IllegalArgumentException("Boundary lap is too short");
            Point first = positions.get(0);
            float finishGap = first.distance(previous);
            closed = finishGap < Math.min(35, Math.max(8, distance * .08f)) && Math.abs(first.y - previous.y) < 8;
            if (closed && finishGap >= .1f) {
                distance += finishGap;
                positions.add(first);
                progress.add(distance);
            }
            points = positions.toArray(new Point[0]);
            distances = new float[progress.size()];
            for (int i = 0; i < distances.length; i++) distances[i] = progress.get(i);
            length = distance;
        }

        Point at(float distance) {
            if (closed) distance = (distance + length) % length;
            else distance = LapViewport.clamp(distance, 0, length);
            int end = LapLog.after(distances, distance);
            if (end == 0) return points[0];
            return points[end - 1].mix(points[end], (distance - distances[end - 1]) / (distances[end] - distances[end - 1]));
        }

        Point crossing(Point origin, float tx, float tz, float distance) {
            float window = length * .065f + 32;
            float best = Float.POSITIVE_INFINITY;
            Point selected = null;
            for (int offset = closed ? -1 : 0; offset <= (closed ? 1 : 0); offset++) {
                float expected = distance + offset * length;
                if (expected + window < 0 || expected - window > length) continue;
                int from = Math.max(1, LapLog.after(distances, expected - window));
                int end = LapLog.upperBound(distances, expected + window);
                for (int i = from; i <= end; i++) {
                    Point a = points[i - 1], b = points[i];
                    float nx = b.x - a.x, nz = b.z - a.z;
                    float advance = tx * nx + tz * nz;
                    if (advance < .35f * (distances[i] - distances[i - 1]) || advance < .01f) continue;
                    float fraction = ((origin.x - a.x) * tx + (origin.z - a.z) * tz) / advance;
                    if (fraction < 0 || fraction > 1) continue;
                    float x = a.x + fraction * nx, z = a.z + fraction * nz;
                    float dx = origin.x - x, dz = origin.z - z;
                    float widthSquared = dx * dx + dz * dz;
                    float height = Math.abs(origin.y - (a.y + fraction * (b.y - a.y)));
                    if (widthSquared < 4 || widthSquared > MAX_WIDTH * MAX_WIDTH || height > 10) continue;
                    float progress = distances[i - 1] + fraction * (distances[i] - distances[i - 1]);
                    float score = widthSquared + height * height * 4 + Math.abs(progress - expected) * .45f;
                    if (score < best) {
                        best = score;
                        selected = a.mix(b, fraction);
                    }
                }
            }
            return selected;
        }
    }
}
