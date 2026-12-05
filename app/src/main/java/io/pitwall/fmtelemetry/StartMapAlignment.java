package io.pitwall.fmtelemetry;

/** Fits a schematic loop to a recorded lap while keeping the game timing line fixed. */
final class StartMapAlignment {
    private static final int SAMPLES = 256;

    static MapAlignment fit(TrackMap map, LapLog lap, float[] start) {
        if (start == null || lap.values.length < 30 || map.worldCoordinates) return null;
        float[] points = map.guide();
        if (points == null) return null;
        float[] planar = points.clone();
        for (int i = 0; i < planar.length; i += 2) planar[i] *= map.aspect;
        float[] reference = sampleLoop(planar, SAMPLES);
        if (reference == null) return null;
        float[] route = new float[(lap.values.length + 1) * 2];
        route[0] = start[0];
        route[1] = start[1];
        for (int i = 0; i < lap.values.length; i++) {
            route[2 * i + 2] = lap.values[i][LapLog.X];
            route[2 * i + 3] = lap.values[i][LapLog.Z];
        }
        float[] game = sampleLoop(route, SAMPLES);
        if (game == null) return null;
        float radius = 0;
        for (int i = 0; i < SAMPLES; i++) {
            game[2 * i] -= start[0];
            game[2 * i + 1] -= start[1];
            radius = Math.max(radius, Math.max(Math.abs(game[2 * i]), Math.abs(game[2 * i + 1])));
        }
        if (radius < 40) return null;
        Fit best = new Fit();
        for (int direction : new int[]{1, -1}) {
            for (int sign : new int[]{1, -1}) {
                for (int offset = 0; offset < SAMPLES; offset++) {
                    best.consider(reference, game, offset, direction, sign);
                }
            }
        }
        double offset = best.offset;
        int direction = best.direction, sign = best.sign;
        for (int step = -12; step <= 12; step++) {
            best.consider(reference, game, offset + step / 12.0, direction, sign);
        }
        if (best.alignment == null || Math.sqrt(best.error / SAMPLES) > Math.max(45, radius * .075)) return null;
        Match result = refine(reference, game, best);
        double tolerance = Math.min(21, Math.max(6, radius * .012));
        if (map.realReference()) {
            double scale = Math.hypot(result.alignment.xx, result.alignment.zx);
            if (scale < .90 || scale > 1.10) return null;
            tolerance = Math.min(11, tolerance);
        }
        if (result.error > SAMPLES * tolerance * tolerance || result.farthest > 9 * tolerance * tolerance) return null;
        MapAlignment match = result.alignment;
        return new MapAlignment(match.xx * map.aspect, match.xy, start[0] + match.x0,
                match.zx * map.aspect, match.zy, start[1] + match.z0);
    }

    static float[] guide(TrackMap map) {
        if (map.contours.length < 2) return null;
        float[][] outlines = new float[map.contours.length][];
        int outside = 0;
        double largestArea = 0;
        for (int i = 0; i < outlines.length; i++) {
            float[] ring = map.contours[i].clone();
            outlines[i] = ring;
            for (int j = 0; j < ring.length; j += 2) ring[j] *= map.aspect;
            double area = 0;
            for (int a = ring.length - 2, b = 0; b < ring.length; a = b, b += 2) {
                area += ring[a] * ring[b + 1] - ring[b] * ring[a + 1];
            }
            if (Math.abs(area) > largestArea) {
                largestArea = Math.abs(area);
                outside = i;
            }
        }
        float[] center = centerline(outlines, outside);
        if (center == null) return null;
        for (int i = 0; i < center.length; i += 2) center[i] /= map.aspect;
        return center;
    }

    private static Match refine(float[] reference, float[] game, Fit seed) {
        int originIndex = (int) Math.floor(seed.offset);
        double t = seed.offset - originIndex;
        double originX = Fit.interpolate(reference, originIndex, t, 0);
        double originY = Fit.interpolate(reference, originIndex, t, 1);
        MapAlignment current = seed.alignment;
        double[] world = new double[reference.length];
        double sum = 0, farthest = 0;
        for (int round = 0; round < 7; round++) {
            for (int i = 0; i < reference.length; i += 2) {
                world[i] = current.x(reference[i], reference[i + 1]);
                world[i + 1] = current.z(reference[i], reference[i + 1]);
            }
            double dot = 0, cross = 0, length = 0;
            sum = farthest = 0;
            for (int i = 1; i < SAMPLES; i++) {
                int expected = originIndex + i * seed.direction;
                double x = game[2 * i], z = game[2 * i + 1];
                double nearest = Double.POSITIVE_INFINITY;
                double sourceX = 0, sourceY = 0;
                for (int j = expected - 6; j <= expected + 6; j++) {
                    int a = Math.floorMod(j, SAMPLES) * 2, b = Math.floorMod(j + 1, SAMPLES) * 2;
                    double dx = world[b] - world[a], dz = world[b + 1] - world[a + 1];
                    double len = dx * dx + dz * dz;
                    if (len < .001) continue;
                    double f = Math.max(0, Math.min(1, ((x - world[a]) * dx + (z - world[a + 1]) * dz) / len));
                    double ex = x - world[a] - f * dx, ez = z - world[a + 1] - f * dz;
                    double error = ex * ex + ez * ez;
                    if (error >= nearest) continue;
                    nearest = error;
                    sourceX = reference[a] + f * (reference[b] - reference[a]) - originX;
                    sourceY = seed.sign * (reference[a + 1] + f * (reference[b + 1] - reference[a + 1]) - originY);
                }
                sum += nearest;
                farthest = Math.max(farthest, nearest);
                dot += sourceX * x + sourceY * z;
                cross += sourceX * z - sourceY * x;
                length += sourceX * sourceX + sourceY * sourceY;
            }
            double a = dot / length, b = cross / length;
            if (round == 6 || !(a * a + b * b > .01)) break;
            current = new MapAlignment(a, -seed.sign * b, -a * originX + seed.sign * b * originY,
                    b, seed.sign * a, -b * originX - seed.sign * a * originY);
        }
        return new Match(current, sum, farthest);
    }

    private static final class Match {
        final MapAlignment alignment;
        final double error, farthest;

        Match(MapAlignment alignment, double error, double farthest) {
            this.alignment = alignment;
            this.error = error;
            this.farthest = farthest;
        }
    }

    private static float[] centerline(float[][] rings, int outside) {
        float[] mid = sampleLoop(rings[outside], SAMPLES * 3);
        if (mid == null) return null;
        for (int i = 0; i < mid.length; i += 2) {
            float x = mid[i], y = mid[i + 1];
            double best = Double.POSITIVE_INFINITY;
            for (int r = 0; r < rings.length; r++) {
                if (r == outside) continue;
                float[] inside = rings[r];
                for (int a = inside.length - 2, b = 0; b < inside.length; a = b, b += 2) {
                    float dx = inside[b] - inside[a], dy = inside[b + 1] - inside[a + 1];
                    float length = dx * dx + dy * dy;
                    if (length == 0) continue;
                    float t = LapViewport.clamp(((x - inside[a]) * dx + (y - inside[a + 1]) * dy) / length, 0, 1);
                    float nx = inside[a] + t * dx, ny = inside[a + 1] + t * dy;
                    float ox = x - nx, oy = y - ny;
                    double distance = ox * ox + oy * oy;
                    if (distance < best) {
                        best = distance;
                        mid[i] = (x + nx) / 2;
                        mid[i + 1] = (y + ny) / 2;
                    }
                }
            }
        }
        float[] smooth = mid.clone();
        for (int i = 0; i < mid.length; i += 2) {
            int a = (i + mid.length - 2) % mid.length, b = (i + 2) % mid.length;
            smooth[i] = .25f * mid[a] + .5f * mid[i] + .25f * mid[b];
            smooth[i + 1] = .25f * mid[a + 1] + .5f * mid[i + 1] + .25f * mid[b + 1];
        }
        return smooth;
    }

    private static float[] sampleLoop(float[] points, int count) {
        int n = points.length / 2;
        double[] distance = new double[n + 1];
        for (int i = 0; i < n; i++) {
            int a = 2 * i, b = 2 * ((i + 1) % n);
            distance[i + 1] = distance[i] + Math.hypot(points[b] - points[a], points[b + 1] - points[a + 1]);
        }
        if (!Double.isFinite(distance[n]) || distance[n] <= 0) return null;
        float[] result = new float[count * 2];
        for (int i = 0, j = 0; i < count; i++) {
            double target = distance[n] * i / count;
            while (j + 1 < n && distance[j + 1] <= target) j++;
            float t = (float) ((target - distance[j]) / (distance[j + 1] - distance[j]));
            int a = j * 2, b = ((j + 1) % n) * 2;
            result[2 * i] = points[a] + t * (points[b] - points[a]);
            result[2 * i + 1] = points[a + 1] + t * (points[b + 1] - points[a + 1]);
        }
        return result;
    }

    private static final class Fit {
        private final double[] x = new double[SAMPLES], y = new double[SAMPLES];
        private double error = Double.POSITIVE_INFINITY, offset;
        private int direction, sign;
        private MapAlignment alignment;

        void consider(float[] ref, float[] game, double offset, int direction, int sign) {
            int origin = (int) Math.floor(offset);
            double t = offset - origin;
            double startX = interpolate(ref, origin, t, 0), startY = interpolate(ref, origin, t, 1);
            double dot = 0, cross = 0, length = 0;
            for (int i = 0; i < SAMPLES; i++) {
                int index = origin + i * direction;
                x[i] = interpolate(ref, index, t, 0) - startX;
                y[i] = sign * (interpolate(ref, index, t, 1) - startY);
                dot += x[i] * game[2 * i] + y[i] * game[2 * i + 1];
                cross += x[i] * game[2 * i + 1] - y[i] * game[2 * i];
                length += x[i] * x[i] + y[i] * y[i];
            }
            if (!(length > 0)) return;
            double a = dot / length, b = cross / length;
            double sum = 0;
            for (int i = 0; i < SAMPLES; i++) {
                double dx = a * x[i] - b * y[i] - game[2 * i];
                double dz = b * x[i] + a * y[i] - game[2 * i + 1];
                double distance = dx * dx + dz * dz;
                sum += distance;
            }
            if (!(sum < error) || a * a + b * b < .01) return;
            error = sum;
            this.offset = offset;
            this.direction = direction;
            this.sign = sign;
            alignment = new MapAlignment(a, -sign * b, -a * startX + sign * b * startY,
                    b, sign * a, -b * startX - sign * a * startY);
        }

        private static double interpolate(float[] points, int index, double t, int axis) {
            int a = 2 * Math.floorMod(index, SAMPLES) + axis;
            int b = 2 * Math.floorMod(index + 1, SAMPLES) + axis;
            return points[a] + t * (points[b] - points[a]);
        }
    }
}
