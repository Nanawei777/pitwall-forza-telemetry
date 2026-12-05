package io.pitwall.fmtelemetry;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Track polygons and, where available, paired traces in metres in the game's X/Z plane. */
final class TrackMap {
    final float[][] contours;
    final float aspect;
    final boolean worldCoordinates;
    private final float[][] widths;
    private final float[] referenceWidths;
    private float[] guide;

    private TrackMap(float[][] contours, float aspect, float[][] widths, boolean worldCoordinates, float[] guide) {
        this(contours, aspect, widths, worldCoordinates, guide, null);
    }

    private TrackMap(float[][] contours, float aspect, float[][] widths, boolean worldCoordinates, float[] guide,
            float[] referenceWidths) {
        this.contours = contours;
        this.aspect = aspect;
        this.widths = widths;
        this.worldCoordinates = worldCoordinates;
        this.guide = guide;
        this.referenceWidths = referenceWidths;
    }

    static TrackMap readRealWidths(InputStream source) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            boolean boundaryPairs = "right_bound_x,right_bound_y,right_bound_z,left_bound_x,left_bound_y,left_bound_z".equals(header);
            if (!boundaryPairs && !"# x_m,y_m,w_tr_right_m,w_tr_left_m".equals(header)) {
                throw new IOException("Unknown reference width format");
            }
            List<float[]> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                String[] columns = line.split(",", -1);
                if (columns.length != (boundaryPairs ? 6 : 4) || rows.size() >= 10000) {
                    throw new IOException("Invalid surveyed track row");
                }
                float[] row = new float[columns.length];
                for (int i = 0; i < row.length; i++) {
                    row[i] = Float.parseFloat(columns[i]);
                    if (!Float.isFinite(row[i])) throw new IOException("Invalid surveyed track coordinate");
                }
                rows.add(row);
            }
            if (rows.size() > 1 && java.util.Arrays.equals(rows.get(0), rows.get(rows.size() - 1))) {
                rows.remove(rows.size() - 1);
            }
            return realProfile(rows, boundaryPairs);
        } catch (NumberFormatException error) {
            throw new IOException("Invalid surveyed track number", error);
        }
    }

    private static TrackMap realProfile(List<float[]> rows, boolean boundaryPairs) throws IOException {
        int count = rows.size();
        if (count < 3) throw new IOException("Incomplete surveyed track");
        float[][] contours = {new float[2 * count], new float[2 * count]};
        float[][] sections = new float[count][];
        float[] center = new float[2 * count], meters = new float[count];
        for (int i = 0; i < count; i++) {
            float[] row = rows.get(i);
            float lx, lz, rx, rz;
            if (boundaryPairs) {
                rx = row[0];
                rz = row[1];
                lx = row[3];
                lz = row[4];
                center[2 * i] = (lx + rx) / 2;
                center[2 * i + 1] = (lz + rz) / 2;
            } else {
                float[] previous = rows.get(i == 0 ? count - 1 : i - 1), next = rows.get((i + 1) % count);
                float dx = next[0] - previous[0], dz = next[1] - previous[1];
                float length = (float) Math.hypot(dx, dz);
                if (length < .01f || row[2] <= 0 || row[3] <= 0) throw new IOException("Invalid reference section");
                float nx = dz / length, nz = -dx / length;
                rx = row[0] + row[2] * nx;
                rz = row[1] + row[2] * nz;
                lx = row[0] - row[3] * nx;
                lz = row[1] - row[3] * nz;
                center[2 * i] = row[0];
                center[2 * i + 1] = row[1];
            }
            meters[i] = (float) Math.hypot(rx - lx, rz - lz);
            if (!(meters[i] >= 2 && meters[i] <= 45)) throw new IOException("Invalid reference width");
            contours[0][2 * i] = lx;
            contours[0][2 * i + 1] = lz;
            contours[1][2 * i] = rx;
            contours[1][2 * i + 1] = rz;
            sections[i] = new float[]{lx, lz, rx, rz};
        }
        for (int i = 0; i < center.length; i += 2) {
            int next = (i + 2) % center.length;
            if (Math.hypot(center[next] - center[i], center[next + 1] - center[i + 1]) > 25) {
                throw new IOException("Gap in surveyed track");
            }
        }
        return new TrackMap(contours, 1, sections, false, center, meters);
    }

    static TrackMap read(InputStream source) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(source))) {
            int version = input.readInt();
            if (version != 1 && version != 2) throw new IOException("Unknown track map version");
            boolean metric = input.readBoolean();
            boolean world = version == 1 ? metric : input.readBoolean();
            float aspect = input.readFloat();
            int count = input.readInt();
            if (!Float.isFinite(aspect) || aspect <= 0 || count < 0 || count > 256) throw new IOException("Invalid map bounds");
            float[][] contours = new float[count][];
            int total = 0;
            for (int i = 0; i < count; i++) {
                int points = input.readInt();
                if (points < 3 || points > 50000 - total) throw new IOException("Invalid map point count");
                total += points;
                contours[i] = readFinite(input, points * 2);
            }
            int sections = input.readInt();
            if ((metric && sections < 2) || (!metric && sections != 0) || sections > 10000) {
                throw new IOException("Invalid width profile");
            }
            float[][] widths = new float[sections][];
            for (int i = 0; i < sections; i++) widths[i] = readFinite(input, 4);
            int points = version == 1 ? 0 : input.readInt();
            if (points < 0 || points > 12000 || (count == 0 && points < 3) || (metric && (!world || count == 0))) {
                throw new IOException("Invalid track route");
            }
            return new TrackMap(contours, aspect, widths, world, points == 0 ? null : readFinite(input, points * 2));
        }
    }

    private static float[] readFinite(DataInputStream input, int count) throws IOException {
        float[] values = new float[count];
        for (int i = 0; i < count; i++) {
            values[i] = input.readFloat();
            if (!Float.isFinite(values[i])) throw new IOException("Invalid map coordinate");
        }
        return values;
    }

    boolean measured() {
        return widths.length > 0;
    }

    boolean realReference() { return referenceWidths != null; }

    static TrackMap fromLap(LapLog lap, float[] start) {
        if (start == null) return null;
        float[] points = new float[(lap.values.length + 1) * 2];
        points[0] = start[0];
        points[1] = start[1];
        for (int i = 0; i < lap.values.length; i++) {
            float x = lap.values[i][LapLog.X], z = lap.values[i][LapLog.Z];
            if (!Float.isFinite(x) || !Float.isFinite(z)) return null;
            points[2 * i + 2] = x;
            points[2 * i + 3] = z;
        }
        return new TrackMap(new float[0][], 1, new float[0][], true, points);
    }

    synchronized float[] guide() {
        if (guide == null && !worldCoordinates && !measured()) guide = StartMapAlignment.guide(this);
        return guide;
    }

    TrackMap align(MapAlignment alignment) {
        float[] route = guide();
        if (route != null && !measured()) {
            return new TrackMap(new float[0][], aspect, widths, true, transform(route, alignment));
        }
        float[][] result = new float[contours.length][];
        for (int i = 0; i < contours.length; i++) {
            result[i] = transform(contours[i], alignment);
        }
        float[][] placedWidths = new float[widths.length][];
        for (int i = 0; i < widths.length; i++) placedWidths[i] = transform(widths[i], alignment);
        return new TrackMap(result, aspect, placedWidths, true,
                route == null ? null : transform(route, alignment), referenceWidths);
    }

    private static float[] transform(float[] source, MapAlignment alignment) {
        float[] result = new float[source.length];
        for (int i = 0; i < source.length; i += 2) {
            result[i] = (float) alignment.x(source[i], source[i + 1]);
            result[i + 1] = (float) alignment.z(source[i], source[i + 1]);
        }
        return result;
    }

    static final class Section {
        final float ax, az, bx, bz;
        private final float sourceWidth;

        Section(float ax, float az, float bx, float bz, float sourceWidth) {
            this.ax = ax;
            this.az = az;
            this.bx = bx;
            this.bz = bz;
            this.sourceWidth = sourceWidth;
        }

        float width() {
            return Float.isFinite(sourceWidth) ? sourceWidth : (float) Math.hypot(bx - ax, bz - az);
        }
    }

    Section nearestSection(float x, float z) {
        if (!worldCoordinates && !realReference()) return null;
        int index = -1;
        float fraction = 0, best = Float.POSITIVE_INFINITY;
        for (int i = 0; i < widths.length; i++) {
            float[] a = widths[i == 0 ? widths.length - 1 : i - 1], b = widths[i];
            float cx = (a[0] + a[2]) / 2, cz = (a[1] + a[3]) / 2;
            float dx = (b[0] + b[2]) / 2 - cx, dz = (b[1] + b[3]) / 2 - cz;
            float distance = dx * dx + dz * dz;
            if (distance < .01f || distance > 25 * 25) continue;
            float t = LapViewport.clamp(((x - cx) * dx + (z - cz) * dz) / distance, 0, 1);
            float ex = x - cx - t * dx, ez = z - cz - t * dz;
            float score = ex * ex + ez * ez;
            if (!(score < best)) continue;
            float spanX = mix(a, b, 2, t) - mix(a, b, 0, t), spanZ = mix(a, b, 3, t) - mix(a, b, 1, t);
            float width = (float) Math.hypot(spanX, spanZ);
            float vicinity = width / 2 + 8;
            if (width < 2 || width > 45 || score > vicinity * vicinity) continue;
            index = i;
            fraction = t;
            best = score;
        }
        if (index < 0) return null;
        int previous = index == 0 ? widths.length - 1 : index - 1;
        float[] a = widths[previous], b = widths[index];
        float sourceWidth = referenceWidths == null ? Float.NaN
                : referenceWidths[previous] + (referenceWidths[index] - referenceWidths[previous]) * fraction;
        return new Section(mix(a, b, 0, fraction), mix(a, b, 1, fraction),
                mix(a, b, 2, fraction), mix(a, b, 3, fraction), sourceWidth);
    }

    private static float mix(float[] a, float[] b, int index, float t) {
        return a[index] + (b[index] - a[index]) * t;
    }
}
