package io.pitwall.fmtelemetry;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteStatement;
import android.util.Log;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

final class LapStore extends SQLiteOpenHelper {
    private static final String CREATE_RECORD_INDEX =
            "CREATE INDEX IF NOT EXISTS lap_track_car_time ON laps (track, car, duration)";
    private static final String CREATE_TRACK_LAYOUTS =
            "CREATE TABLE track_layouts (track INTEGER PRIMARY KEY, outline BLOB NOT NULL)";

    LapStore(Context context) {
        super(context, "laps.db", null, 7);
    }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE laps (id INTEGER PRIMARY KEY, lap INTEGER NOT NULL,"
                + " duration INTEGER NOT NULL, track INTEGER NOT NULL, car INTEGER NOT NULL,"
                + " recorded_at INTEGER NOT NULL,"
                + " sample_count INTEGER NOT NULL DEFAULT 0,"
                + " complete_log INTEGER NOT NULL DEFAULT 0, log BLOB,"
                + " estimated INTEGER NOT NULL DEFAULT 0, car_class INTEGER, pi INTEGER)");
        database.execSQL(CREATE_RECORD_INDEX);
        database.execSQL(CREATE_TRACK_LAYOUTS);
    }

    @Override public void onUpgrade(SQLiteDatabase database, int from, int to) {
        if (from < 1 || from >= to || to != 7) {
            throw new IllegalStateException("Unknown lap database version " + from);
        }
        if (from < 2) database.execSQL(CREATE_RECORD_INDEX);
        if (from < 3) {
            database.execSQL("ALTER TABLE laps ADD COLUMN sample_count INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE laps ADD COLUMN complete_log INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE laps ADD COLUMN log BLOB");
        }
        if (from < 4) database.execSQL(CREATE_TRACK_LAYOUTS);
        if (from < 6) database.execSQL("ALTER TABLE laps ADD COLUMN estimated INTEGER NOT NULL DEFAULT 0");
        if (from < 7) {
            database.execSQL("ALTER TABLE laps ADD COLUMN car_class INTEGER");
            database.execSQL("ALTER TABLE laps ADD COLUMN pi INTEGER");
        }
    }

    LapTracker.Lap save(LapTracker.Lap lap, LapLog log) throws IOException {
        ContentValues values = new ContentValues();
        values.put("lap", lap.number);
        values.put("duration", lap.milliseconds);
        values.put("track", lap.track);
        values.put("car", lap.car);
        if (lap.carClass >= 0) values.put("car_class", lap.carClass);
        if (lap.pi > 0) values.put("pi", lap.pi);
        values.put("recorded_at", lap.recordedAt);
        values.put("estimated", lap.estimated ? 1 : 0);
        if (log != null) {
            values.put("sample_count", log.values.length);
            values.put("complete_log", log.complete ? 1 : 0);
            values.put("log", log.encode());
        }
        long id = getWritableDatabase().insertOrThrow("laps", null, values);
        return new LapTracker.Lap(lap.number, lap.milliseconds, lap.track, lap.car, lap.recordedAt,
                id, log == null ? 0 : log.values.length, log != null && log.complete, lap.estimated, lap.carClass, lap.pi);
    }

    LapLog loadLog(LapTracker.Lap lap) throws IOException {
        try (Cursor rows = getReadableDatabase().query("laps", new String[]{"log"},
                LAP_IDENTITY, lapIdentity(lap), null, null, null)) {
            return rows.moveToFirst() && !rows.isNull(0)
                    ? LapLog.decode(rows.getBlob(0), lap.completeLog) : null;
        }
    }

    TrackLayout loadTrackLayout(int track) {
        try (Cursor row = getReadableDatabase().query("track_layouts", new String[]{"outline"},
                "track = ?", new String[]{Integer.toString(track)}, null, null, null)) {
            return row.moveToFirst() ? TrackLayout.decode(row.getBlob(0)) : null;
        } catch (IOException error) {
            Log.w("Pitwall", "Track layout could not be read", error);
            return null;
        }
    }

    boolean hasTrackLayouts() {
        try (Cursor row = getReadableDatabase().query("track_layouts", new String[]{"track"},
                null, null, null, null, null, "1")) {
            return row.moveToFirst();
        }
    }

    Map<Integer, byte[]> exportTrackLayouts() {
        Map<Integer, byte[]> layouts = new LinkedHashMap<>();
        try (Cursor rows = getReadableDatabase().query("track_layouts", new String[]{"track", "outline"},
                null, null, null, null, "track")) {
            while (rows.moveToNext()) layouts.put(rows.getInt(0), rows.getBlob(1));
        }
        return layouts;
    }

    void saveTrackLayout(int track, TrackLayout layout) throws IOException {
        ContentValues values = new ContentValues();
        values.put("track", track);
        values.put("outline", layout.encode());
        if (getWritableDatabase().insertWithOnConflict("track_layouts", null, values, SQLiteDatabase.CONFLICT_REPLACE) == -1) {
            throw new SQLiteException("Track layout could not be saved");
        }
    }

    List<LapTracker.Lap> boundaryLaps(int track) {
        return queryLaps("SELECT lap, duration, track, car, recorded_at, id, sample_count, complete_log, estimated, car_class, pi"
                        + " FROM laps WHERE track = ? AND complete_log = 1 AND sample_count > 0 ORDER BY id DESC",
                new String[]{Integer.toString(track)});
    }

    List<LapTracker.Lap> alignmentLaps(int track, long selectedId) {
        return queryLaps("SELECT lap, duration, track, car, recorded_at, id, sample_count, complete_log, estimated, car_class, pi"
                        + " FROM laps WHERE track = ? AND id <> ? AND sample_count >= 30 ORDER BY id DESC LIMIT 12",
                new String[]{Integer.toString(track), Long.toString(selectedId)});
    }

    List<LapTracker.Lap> comparisons(LapTracker.Lap lap) {
        String sql = "SELECT lap, duration, track, car, recorded_at, id, sample_count, complete_log, estimated, car_class, pi"
                + " FROM laps WHERE track = ? AND id <> ? AND complete_log = 1"
                + " ORDER BY (car = ?) DESC, duration, id";
        return queryLaps(sql, new String[]{Integer.toString(lap.track), Long.toString(lap.id),
                Integer.toString(lap.car)});
    }

    List<LapTracker.Lap> find(boolean fastest, Set<Integer> tracks, Set<Integer> cars, int limit) {
        String selection = "duration > 0" + (fastest ? " AND track >= 0 AND car >= 0 AND estimated = 0" : "")
                + in("track", tracks) + in("car", cars);

        // Resolve equal times to the earliest saved lap. The index lets SQLite
        // find that row for each track layout and car without scanning its history.
        String query = fastest
                ? "SELECT p.lap, p.duration, p.track, p.car, p.recorded_at, p.id, p.sample_count, p.complete_log, p.estimated, p.car_class, p.pi FROM"
                    + " (SELECT DISTINCT track, car FROM laps WHERE " + selection + ") pairs"
                    + " JOIN laps p ON p.id = (SELECT id FROM laps WHERE track = pairs.track"
                    + " AND car = pairs.car AND duration > 0 AND estimated = 0 ORDER BY duration, id LIMIT 1)"
                    + " ORDER BY p.track, p.duration, p.id LIMIT ?"
                : "SELECT lap, duration, track, car, recorded_at, id, sample_count, complete_log, estimated, car_class, pi"
                    + " FROM laps WHERE " + selection
                    + " ORDER BY id DESC LIMIT ?";

        return queryLaps(query, new String[]{Integer.toString(limit)});
    }

    private List<LapTracker.Lap> queryLaps(String query, String[] arguments) {
        List<LapTracker.Lap> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(query, arguments)) {
            while (rows.moveToNext()) {
                result.add(new LapTracker.Lap(rows.getInt(0), rows.getLong(1),
                        rows.getInt(2), rows.getInt(3), rows.getLong(4), rows.getLong(5),
                        rows.getInt(6), rows.getInt(7) != 0, rows.getInt(8) != 0,
                        rows.isNull(9) ? -1 : rows.getInt(9), rows.isNull(10) ? -1 : rows.getInt(10)));
            }
        }
        return result;
    }

    List<Integer> recordedIds(boolean track) {
        String column = track ? "track" : "car";
        List<Integer> ids = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().query(true, "laps", new String[]{column},
                "duration > 0", null, null, null, null, null)) {
            while (rows.moveToNext()) ids.add(rows.getInt(0));
        }
        return ids;
    }

    enum Cleanup { LOGS, KEEP_FASTEST }

    static final class CleanupPlan {
        final Cleanup action;
        final String selection;
        final List<LapTracker.Lap> candidates;
        final long count;

        CleanupPlan(Cleanup action, String selection, List<LapTracker.Lap> candidates) {
            this.action = action;
            this.selection = selection;
            this.candidates = candidates;
            this.count = candidates.size();
        }
    }

    CleanupPlan previewCleanup(Cleanup action, Set<Integer> tracks, Set<Integer> cars) {
        SQLiteDatabase database = getReadableDatabase();
        long cutoff = DatabaseUtils.longForQuery(database, "SELECT COALESCE(MAX(id), 0) FROM laps", null);
        String selection = "id <= " + cutoff + in("track", tracks) + in("car", cars);
        if (action == Cleanup.LOGS) selection += " AND sample_count > 0";
        if (action == Cleanup.KEEP_FASTEST) {
            selection += " AND track >= 0 AND car >= 0 AND duration > 0 AND estimated = 0"
                    + " AND EXISTS (SELECT 1 FROM laps quicker WHERE quicker.track = laps.track"
                    + " AND quicker.car = laps.car AND quicker.id <= " + cutoff
                    + " AND quicker.duration > 0 AND quicker.estimated = 0 AND (quicker.duration < laps.duration"
                    + " OR (quicker.duration = laps.duration AND quicker.id < laps.id)))";
        }
        // During confirmation a rewind can remove the highest row and SQLite can reuse
        // its ID for the replacement lap. Only the exact previewed rows may be touched.
        List<LapTracker.Lap> candidates = queryLaps("SELECT lap, duration, track, car, recorded_at, id,"
                + " sample_count, complete_log, estimated, car_class, pi FROM laps WHERE " + selection, null);
        return new CleanupPlan(action, selection, candidates);
    }

    int clean(CleanupPlan plan) {
        SQLiteDatabase database = getWritableDatabase();
        int rows;
        String operation = plan.action == Cleanup.LOGS
                ? "UPDATE laps SET sample_count = 0, complete_log = 0, log = NULL" : "DELETE FROM laps";
        database.beginTransaction();
        try {
            // Recheck the selection as well, in case the faster lap was itself undone.
            rows = changeLaps(database, plan.candidates, operation + " WHERE " + LAP_IDENTITY
                    + " AND " + plan.selection);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
        reclaimSpace(database, rows);
        return rows;
    }

    int deleteSelected(List<LapTracker.Lap> laps) {
        SQLiteDatabase database = getWritableDatabase();
        int rows;
        database.beginTransaction();
        try {
            rows = deleteLaps(database, laps);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
        reclaimSpace(database, rows);
        return rows;
    }

    LapLog undoLaps(List<LapTracker.Lap> undone, LapTracker.Lap restore) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            LapLog log = null;
            if (restore != null && restore.sampleCount > 0) {
                try (Cursor row = database.query("laps", new String[]{"log"}, LAP_IDENTITY,
                        lapIdentity(restore), null, null, null)) {
                    if (row.moveToFirst() && !row.isNull(0)) {
                        log = LapLog.decode(row.getBlob(0), restore.completeLog);
                    }
                } catch (IOException error) {
                    Log.w("Pitwall", "The rewound lap has an unreadable log", error);
                }
            }
            deleteLaps(database, undone);
            database.setTransactionSuccessful();
            return log;
        } finally {
            database.endTransaction();
        }
    }

    private static final String LAP_IDENTITY =
            "id = ? AND recorded_at = ? AND lap = ? AND track = ? AND car = ? AND duration = ?";

    private static String[] lapIdentity(LapTracker.Lap lap) {
        return new String[]{Long.toString(lap.id), Long.toString(lap.recordedAt), Integer.toString(lap.number),
                Integer.toString(lap.track), Integer.toString(lap.car), Long.toString(lap.milliseconds)};
    }

    private int deleteLaps(SQLiteDatabase database, List<LapTracker.Lap> laps) {
        return changeLaps(database, laps, "DELETE FROM laps WHERE " + LAP_IDENTITY);
    }

    private int changeLaps(SQLiteDatabase database, List<LapTracker.Lap> laps, String sql) {
        int rows = 0;
        // Match the original row even if SQLite reuses an ID after another cleanup.
        try (SQLiteStatement change = database.compileStatement(sql)) {
            for (LapTracker.Lap lap : laps) {
                change.bindLong(1, lap.id);
                change.bindLong(2, lap.recordedAt);
                change.bindLong(3, lap.number);
                change.bindLong(4, lap.track);
                change.bindLong(5, lap.car);
                change.bindLong(6, lap.milliseconds);
                rows += change.executeUpdateDelete();
            }
        }
        return rows;
    }

    private void reclaimSpace(SQLiteDatabase database, int rows) {
        if (rows == 0) return;
        try {
            database.execSQL("VACUUM");
        } catch (SQLiteException error) {
            Log.w("Pitwall", "Cleared lap data. Unused pages will be reused.", error);
        }
    }

    private static String in(String column, Set<Integer> ids) {
        if (ids.isEmpty()) return "";
        // IDs are game-supplied integers, so multi-select avoids SQLite's bind
        // variable limit without admitting user-controlled SQL text.
        StringJoiner values = new StringJoiner(", ", " AND " + column + " IN (", ")");
        for (int id : ids) values.add(Integer.toString(id));
        return values.toString();
    }
}
