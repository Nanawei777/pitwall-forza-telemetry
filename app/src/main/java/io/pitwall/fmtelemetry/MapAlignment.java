package io.pitwall.fmtelemetry;

import java.util.List;

final class MapAlignment {
    static final class PointPair {
        final double u, v, x, z;

        PointPair(double u, double v, double x, double z) {
            this.u = u;
            this.v = v;
            this.x = x;
            this.z = z;
        }
    }

    final double xx, xy, x0, zx, zy, z0;
    final double determinant;

    MapAlignment(double xx, double xy, double x0, double zx, double zy, double z0) {
        this.xx = xx;
        this.xy = xy;
        this.x0 = x0;
        this.zx = zx;
        this.zy = zy;
        this.z0 = z0;
        determinant = xx * zy - xy * zx;
        if (!Double.isFinite(determinant) || Math.abs(determinant) < .01
                || !Double.isFinite(x0) || !Double.isFinite(z0)) {
            throw new IllegalArgumentException("Map points are collinear or invalid");
        }
    }

    static MapAlignment fit(List<PointPair> pairs) {
        return fit(pairs, false);
    }

    static MapAlignment fit(List<PointPair> pairs, boolean pinStart) {
        if (pairs.size() < 3) throw new IllegalArgumentException("At least three points are needed");
        double u = 0, v = 0, x = 0, z = 0;
        if (pinStart) {
            PointPair start = pairs.get(0);
            u = start.u;
            v = start.v;
            x = start.x;
            z = start.z;
        } else {
            for (PointPair p : pairs) {
                u += p.u;
                v += p.v;
                x += p.x;
                z += p.z;
            }
            int n = pairs.size();
            u /= n;
            v /= n;
            x /= n;
            z /= n;
        }
        double uu = 0, uv = 0, vv = 0, ux = 0, vx = 0, uz = 0, vz = 0;
        for (PointPair p : pairs) {
            double a = p.u - u, b = p.v - v;
            uu += a * a;
            uv += a * b;
            vv += b * b;
            ux += a * (p.x - x);
            vx += b * (p.x - x);
            uz += a * (p.z - z);
            vz += b * (p.z - z);
        }
        double d = uu * vv - uv * uv;
        if (d < 1e-10 || d < uu * vv * .002) throw new IllegalArgumentException("Control points are too close to a line");
        double xx = (ux * vv - vx * uv) / d, xy = (vx * uu - ux * uv) / d;
        double zx = (uz * vv - vz * uv) / d, zy = (vz * uu - uz * uv) / d;
        return new MapAlignment(xx, xy, x - xx * u - xy * v, zx, zy, z - zx * u - zy * v);
    }

    double x(double u, double v) { return xx * u + xy * v + x0; }
    double z(double u, double v) { return zx * u + zy * v + z0; }
    double u(double x, double z) { return ((x - x0) * zy - (z - z0) * xy) / determinant; }
    double v(double x, double z) { return ((z - z0) * xx - (x - x0) * zx) / determinant; }

    double error(PointPair pair) {
        return Math.hypot(x(pair.u, pair.v) - pair.x, z(pair.u, pair.v) - pair.z);
    }

    MapAlignment flipZ() {
        return new MapAlignment(xx, xy, x0, -zx, -zy, -z0);
    }
}
