package io.pitwall.fmtelemetry;

import android.graphics.Bitmap;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class TrackOutline {
    private static final int MAX_POINTS = 30000;
    static final int X = 0, Z = 1, LEFT_X = 2, LEFT_Z = 3, RIGHT_X = 4, RIGHT_Z = 5;
    final float[][] points;

    private TrackOutline(float[][] points) {
        this.points = points;
    }

    static TrackOutline fromLap(LapLog lap, Bitmap image, MapAlignment alignment) {
        List<float[]> center = new ArrayList<>();
        float[] last = null;
        for (int i = 0; i < lap.values.length; i++) {
            float[] sample = lap.values[i];
            float x = sample[LapLog.X], z = sample[LapLog.Z];
            if (!Float.isFinite(x) || !Float.isFinite(z) || (i > 0 && lap.hasGap(i - 1, i))) {
                center.add(null);
                last = null;
            }
            if (!Float.isFinite(x) || !Float.isFinite(z)) continue;
            if (last != null && Math.hypot(x - last[X], z - last[Z]) < 2.5) continue;
            last = new float[]{x, z};
            center.add(last);
        }
        return fromLine(center, image, alignment);
    }

    static TrackOutline fromLine(List<float[]> center, Bitmap image, MapAlignment alignment) {
        float[][] points = new float[center.size()][];
        for (int i = 0; i < points.length; i++) {
            float[] point = center.get(i);
            if (point == null) continue;
            float x = point[X], z = point[Z];
            points[i] = new float[]{x, z, Float.NaN, Float.NaN, Float.NaN, Float.NaN};
            float[] a = i == 0 || center.get(i - 1) == null ? point : center.get(i - 1);
            float[] b = i == points.length - 1 || center.get(i + 1) == null ? point : center.get(i + 1);
            double size = Math.hypot(b[X] - a[X], b[Z] - a[Z]);
            if (size < .5) continue;
            double nx = -(b[Z] - a[Z]) / size, nz = (b[X] - a[X]) / size;
            long origin = pixel(image, alignment, x, z);
            if (origin < 0 || (origin >>> 24) < 32) continue;
            float left = edge(image, alignment, x, z, nx, nz, origin);
            float right = edge(image, alignment, x, z, -nx, -nz, origin);
            if (left < 1 || right < 1 || left + right < 3) continue;
            points[i][LEFT_X] = (float) (x + nx * left);
            points[i][LEFT_Z] = (float) (z + nz * left);
            points[i][RIGHT_X] = (float) (x - nx * right);
            points[i][RIGHT_Z] = (float) (z - nz * right);
        }
        return new TrackOutline(points);
    }

    private static float edge(Bitmap image, MapAlignment map, float x, float z, double dx, double dz, long origin) {
        float first = -1;
        for (float distance = .75f; distance <= 22; distance += .75f) {
            long color = pixel(image, map, x + dx * distance, z + dz * distance);
            if (color < 0) return -1;
            if (colorDifference((int) color, (int) origin) < 42) first = -1;
            else if (first < 0) first = distance;
            else if (distance - first >= 1.5f) return first - .375f;
        }
        return -1;
    }

    private static long pixel(Bitmap image, MapAlignment map, double x, double z) {
        double u = map.u(x, z), v = map.v(x, z);
        if (!(u >= 0 && u < 1 && v >= 0 && v < 1)) return -1;
        return Integer.toUnsignedLong(image.getPixel((int) (u * image.getWidth()), (int) (v * image.getHeight())));
    }

    private static int colorDifference(int a, int b) {
        int maximum = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            maximum = Math.max(maximum, Math.abs(((a >> shift) & 255) - ((b >> shift) & 255)));
        }
        return maximum;
    }

    void write(DataOutputStream output) throws IOException {
        if (points.length > MAX_POINTS) throw new IOException("Too many track outline points");
        output.writeInt(points.length);
        for (float[] point : points) {
            output.writeBoolean(point != null);
            if (point != null) for (float value : point) output.writeFloat(value);
        }
    }

    static TrackOutline read(DataInputStream input) throws IOException {
        int count = input.readInt();
        if (count < 0 || count > MAX_POINTS) throw new IOException("Invalid track outline size");
        float[][] points = new float[count][];
        for (int i = 0; i < count; i++) {
            if (!input.readBoolean()) continue;
            points[i] = new float[6];
            for (int field = 0; field < points[i].length; field++) points[i][field] = input.readFloat();
        }
        return new TrackOutline(points);
    }
}
