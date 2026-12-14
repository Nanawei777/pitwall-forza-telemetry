package io.pitwall.fmtelemetry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Published dimensions for a standalone schematic. These are never used for lap alignment. */
final class PublishedTrackWidths {
    static final String FILE_NAME = "real-track-widths/published-widths.tsv";
    final String caption;
    private final float lapMeters, widthMeters;

    private PublishedTrackWidths(float lapMeters, float widthMeters, String caption) {
        this.lapMeters = lapMeters;
        this.widthMeters = widthMeters;
        this.caption = caption;
    }

    static Map<Integer, PublishedTrackWidths> read(InputStream source) throws IOException {
        if (source == null) return Collections.emptyMap();
        Map<Integer, PublishedTrackWidths> entries = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] columns = line.split("\t", -1);
                if (columns.length != 4 || columns[3].isEmpty()) throw new IOException("Invalid published width row");
                int track = Integer.parseInt(columns[0]);
                float length = Float.parseFloat(columns[1]), width = Float.parseFloat(columns[2]);
                if (!(track >= 0 && length >= 1000 && length <= 30000 && width >= 2 && width <= 45)
                        || entries.put(track, new PublishedTrackWidths(length, width, columns[3])) != null) {
                    throw new IOException("Invalid published track dimensions");
                }
            }
        } catch (NumberFormatException error) {
            throw new IOException("Invalid published track number", error);
        }
        return Collections.unmodifiableMap(entries);
    }

    float[][] preview(TrackMap map) {
        float[] route = map.guide();
        if (route == null || route.length < 6) return null;
        float[] planar = route.clone();
        if (!map.worldCoordinates) {
            for (int i = 0; i < planar.length; i += 2) {
                planar[i] *= map.aspect;
                planar[i + 1] = -planar[i + 1];
            }
        }
        double length = 0;
        for (int i = 0; i < planar.length; i += 2) {
            int next = (i + 2) % planar.length;
            length += Math.hypot(planar[next] - planar[i], planar[next + 1] - planar[i + 1]);
        }
        if (!(length > 0)) return null;
        int count = Math.round(lapMeters / 4);
        float[] center = StartMapAlignment.sampleLoop(planar, count);
        if (center == null) return null;
        float scale = (float) (lapMeters / length);
        float[][] edges = {new float[center.length], new float[center.length]};
        for (int i = 0; i < center.length; i += 2) {
            int previous = (i + center.length - 2) % center.length, next = (i + 2) % center.length;
            float dx = center[next] - center[previous], dz = center[next + 1] - center[previous + 1];
            double chord = Math.hypot(dx, dz);
            if (!(chord > 0)) return null;
            float x = (center[i] - center[0]) * scale, z = (center[i + 1] - center[1]) * scale;
            float ox = (float) (dz / chord * widthMeters / 2), oz = (float) (-dx / chord * widthMeters / 2);
            edges[0][i] = x - ox;
            edges[0][i + 1] = z - oz;
            edges[1][i] = x + ox;
            edges[1][i + 1] = z + oz;
        }
        return edges;
    }
}
