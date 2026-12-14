package io.pitwall.fmtelemetry;

import android.content.res.Resources;
import android.util.Log;
import android.util.SparseArray;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ForzaCatalog {
    static final class Entry {
        final int id;
        final String name;

        Entry(int id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override public String toString() { return name; }
    }
    private final SparseArray<String> trackNames;
    private final SparseArray<String> carNames;

    ForzaCatalog(Resources resources) {
        trackNames = load(resources, R.raw.fm8_tracks);
        carNames = load(resources, R.raw.fm8_cars);
    }

    String trackName(int id) {
        if (id == Telemetry.UNKNOWN_TRACK) return "赛道未提供";
        return trackNames.get(id, "未知赛道 #" + id);
    }

    String carName(int id) {
        return carNames.get(id, "未知车辆 #" + id);
    }

    String liveTrackName(int id) {
        return id == Telemetry.UNKNOWN_TRACK ? "赛道未提供" : trackNames.get(id, "未知赛道");
    }

    String liveCarName(int id) {
        return carNames.get(id, "未知车辆");
    }

    List<Entry> entries(boolean tracks) {
        SparseArray<String> names = tracks ? trackNames : carNames;
        List<Entry> entries = new ArrayList<>(names.size());
        for (int i = 0; i < names.size(); i++) entries.add(new Entry(names.keyAt(i), names.valueAt(i)));
        entries.sort(Comparator.comparing(entry -> entry.name, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    private static SparseArray<String> load(Resources resources, int resourceId) {
        SparseArray<String> names = new SparseArray<>();
        try (BufferedReader rows = new BufferedReader(new InputStreamReader(
                resources.openRawResource(resourceId), StandardCharsets.UTF_8))) {
            String row;
            while ((row = rows.readLine()) != null) {
                int separator = row.indexOf('\t');
                if (separator > 0 && separator < row.length() - 1) {
                    names.put(Integer.parseInt(row.substring(0, separator)), row.substring(separator + 1));
                }
            }
        } catch (IOException | NumberFormatException error) {
            Log.e("Pitwall", "Could not load Forza ordinal catalog", error);
        }
        return names;
    }
}
