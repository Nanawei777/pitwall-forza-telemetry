package io.pitwall.fmtelemetry;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.AtomicFile;
import android.util.Log;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class TrackPhoto {
    private static final int VERSION = 2;
    final Bitmap image;
    final MapAlignment alignment;
    final String credit;
    final TrackOutline outline;

    private TrackPhoto(Bitmap image, MapAlignment alignment, String credit, TrackOutline outline) {
        this.image = image;
        this.alignment = alignment;
        this.credit = credit;
        this.outline = outline;
    }

    static TrackPhoto fromLap(Bitmap image, MapAlignment alignment, String credit, LapLog lap) {
        return new TrackPhoto(image, alignment, credit, TrackOutline.fromLap(lap, image, alignment));
    }

    static TrackPhoto load(Context context, int track, LapLog log, boolean allowBuiltIn) {
        AtomicFile file = storage(context, track);
        try (DataInputStream input = new DataInputStream(file.openRead())) {
            int version = input.readInt();
            if (version < 1 || version > VERSION) throw new IOException("Unknown track photo version");
            MapAlignment alignment = new MapAlignment(input.readDouble(), input.readDouble(), input.readDouble(),
                    input.readDouble(), input.readDouble(), input.readDouble());
            String credit = input.readUTF();
            TrackOutline outline = version == 2 ? TrackOutline.read(input) : null;
            Bitmap image = BitmapFactory.decodeStream(input);
            if (image == null) throw new IOException("Track photo was unreadable");
            return outline == null ? fromLap(image, alignment, credit, log)
                    : new TrackPhoto(image, alignment, credit, outline);
        } catch (java.io.FileNotFoundException ignored) {
            return allowBuiltIn ? builtIn(context, track, log) : null;
        } catch (IOException | IllegalArgumentException error) {
            Log.w("Pitwall", "Saved photo could not be loaded", error);
            return allowBuiltIn ? builtIn(context, track, log) : null;
        }
    }

    void save(Context context, int track) throws IOException {
        AtomicFile file = storage(context, track);
        FileOutputStream stream = file.startWrite();
        try {
            DataOutputStream output = new DataOutputStream(stream);
            output.writeInt(VERSION);
            output.writeDouble(alignment.xx);
            output.writeDouble(alignment.xy);
            output.writeDouble(alignment.x0);
            output.writeDouble(alignment.zx);
            output.writeDouble(alignment.zy);
            output.writeDouble(alignment.z0);
            output.writeUTF(credit);
            outline.write(output);
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Track photo compression failed");
            output.flush();
            file.finishWrite(stream);
        } catch (IOException | RuntimeException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    static Bitmap readImage(Context context, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth < 32 || options.outHeight < 32) throw new IOException("Track image is too small or invalid");
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 3072) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            Bitmap image = BitmapFactory.decodeStream(input, null, options);
            if (image == null) throw new IOException("Unsupported track image");
            return image;
        }
    }

    private static AtomicFile storage(Context context, int track) {
        return new AtomicFile(new File(context.getFilesDir(), "track-photo-v25-" + track + ".bin"));
    }

    static void discardLegacy(Context context) {
        File[] files = context.getFilesDir().listFiles((directory, name) -> name.matches("track-photo-\\d+\\.bin(\\.(bak|new))?"));
        if (files == null) return;
        for (File file : files) {
            if (!file.delete() && file.exists()) Log.w("Pitwall", "Could not remove old calibration " + file.getName());
        }
    }

    private static TrackPhoto builtIn(Context context, int track, LapLog log) {
        int resource, geometry;
        String credit;
        double[] bounds;
        double[][] references;
        if (track == 32 || track == 33) {
            resource = R.drawable.ortho_nurburgring;
            geometry = track == 32 ? R.raw.course_nordschleife : R.raw.course_nurburgring_gp;
            credit = "© OpenStreetMap contributors · ODbL 1.0\n©GeoBasis-DE / LVermGeoRP (2026), dl-de/by-2-0 · www.lvermgeo.rlp.de [Daten bearbeitet]";
            bounds = new double[]{769400, 6501000, 779100, 6512300};
            references = track == 32 ? NORTH : GP;
        } else if (track == 530) {
            resource = R.drawable.ortho_spa;
            geometry = R.raw.course_spa;
            credit = "© OpenStreetMap contributors · ODbL 1.0\nService public de Wallonie (SPW) · Orthophotos 2024 · CC BY 4.0";
            bounds = new double[]{662400, 6520400, 666000, 6526100};
            references = SPA;
        } else {
            return null;
        }
        MapAlignment alignment = fromGeography(references, bounds);
        MapAlignment inverted = alignment.flipZ();
        if (coverage(inverted, log) > coverage(alignment, log)) alignment = inverted;
        Bitmap image = BitmapFactory.decodeResource(context.getResources(), resource);
        if (image == null) return null;
        try {
            List<float[]> center = trackLine(context, geometry, alignment, bounds);
            TrackOutline outline = TrackOutline.fromLine(center, image, alignment);
            return new TrackPhoto(image, alignment, credit, outline);
        } catch (IOException | IllegalArgumentException error) {
            Log.w("Pitwall", "Built-in track line could not be read", error);
            return null;
        }
    }

    private static int coverage(MapAlignment alignment, LapLog log) {
        int count = 0;
        for (int i = 0; i < log.values.length; i += Math.max(1, log.values.length / 250)) {
            float[] sample = log.values[i];
            double u = alignment.u(sample[LapLog.X], sample[LapLog.Z]);
            double v = alignment.v(sample[LapLog.X], sample[LapLog.Z]);
            if (u >= 0 && u <= 1 && v >= 0 && v <= 1) count++;
        }
        return count;
    }

    private static MapAlignment fromGeography(double[][] references, double[] bounds) {
        List<MapAlignment.PointPair> points = new ArrayList<>();
        for (double[] point : references) {
            points.add(new MapAlignment.PointPair(longitude(point[2], bounds), latitude(point[3], bounds),
                    point[0], point[1]));
        }
        return MapAlignment.fit(points);
    }

    private static double longitude(double degrees, double[] bounds) {
        double east = 6378137 * Math.toRadians(degrees);
        return (east - bounds[0]) / (bounds[2] - bounds[0]);
    }

    private static double latitude(double degrees, double[] bounds) {
        double north = 6378137 * Math.log(Math.tan(Math.PI / 4 + Math.toRadians(degrees) / 2));
        return (bounds[3] - north) / (bounds[3] - bounds[1]);
    }

    private static List<float[]> trackLine(Context context, int resource, MapAlignment alignment, double[] bounds) throws IOException {
        List<float[]> center = new ArrayList<>();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                context.getResources().openRawResource(resource), StandardCharsets.UTF_8))) {
            float[] previous = null;
            String row;
            while ((row = input.readLine()) != null) {
                String[] pair = row.split("\t");
                if (pair.length != 2) throw new IOException("Invalid track coordinate row");
                double u = longitude(Double.parseDouble(pair[0]), bounds), v = latitude(Double.parseDouble(pair[1]), bounds);
                float x = (float) alignment.x(u, v), z = (float) alignment.z(u, v);
                if (previous != null) {
                    float dx = x - previous[0], dz = z - previous[1];
                    int parts = (int) Math.ceil(Math.hypot(dx, dz) / 4);
                    for (int i = 1; i < parts; i++) center.add(new float[]{previous[0] + i * dx / parts, previous[1] + i * dz / parts});
                }
                previous = new float[]{x, z};
                center.add(previous);
            }
        }
        return center;
    }

    // Control point observations from vgarcia007/simhub-live-map (FM8).
    // Columns are SimHub world X/Y and WGS84 longitude/latitude.
    private static final double[][] NORTH = {
        {845.249, -1175.499, 6.949010, 50.338832}, {-1072.190, -3434.120, 6.921315, 50.358592},
        {3568.911, -4827.617, 6.985946, 50.372251}
    };
    private static final double[][] GP = {
        {572.820, -664.168, 6.94536990, 50.33401531}, {263.395, -425.778, 6.94108307, 50.33179769},
        {134.955, -246.451, 6.93933290, 50.33004778}, {60.157, -154.114, 6.93828347, 50.32928181},
        {619.239, -959.549, 6.94597626, 50.33676433}, {699.015, -790.920, 6.94715903, 50.33524108}
    };
    private static final double[][] SPA = {
        {-239.501, 783.032, 5.96500364, 50.44424637}, {-410.252, 603.978, 5.96848998, 50.44398521},
        {-3.301, 329.698, 5.96661493, 50.43976655}
    };
}
