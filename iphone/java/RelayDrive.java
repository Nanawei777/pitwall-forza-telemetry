package io.pitwall.fmtelemetry;

import java.io.IOException;
import java.util.*;

final class RelayDrive {
    private static final long LIVE_MS = 1600, SLIP_MS = 150;
    private final RelayLaps store;
    private final LapTracker tracker = new LapTracker();
    private final LapLog.Recorder recorder = new LapLog.Recorder();
    private final RaceTimeline timeline = new RaceTimeline();
    private final NavigableMap<Integer, LapTracker.Lap> session = new TreeMap<>();
    private final ArrayDeque<float[]> trail = new ArrayDeque<>();
    private Telemetry last;
    private long seen = -1, sampled, invalid = -1;
    private int invalidSize, revision;
    private boolean active, storageError, recording = true, details = true;

    RelayDrive(RelayLaps store) { this.store = store; }

    synchronized void settings(boolean record, boolean log) {
        if (record == recording && log == details) return;
        recording = record;
        details = log;
        reset();
    }

    synchronized void accept(Telemetry frame, int bytes) {
        long now = clock();
        if (frame == null) {
            invalid = now;
            invalidSize = bytes;
            return;
        }
        if (!frame.racing) {
            seen = now;
            active = false;
            return;
        }
        boolean continuous = live(now);
        var change = timeline.classify(last, frame, continuous);
        if (change == RaceTimeline.Change.WAIT) return;
        if (change == RaceTimeline.Change.RESTART) reset();
        if (change == RaceTimeline.Change.REWIND && recording) {
            try {
                rewind(timeline.resumePoint());
            } catch (IOException error) {
                report(error);
                return;
            }
        }
        if (!continuous || change != RaceTimeline.Change.FORWARD) trail.clear();
        last = frame;
        seen = now;
        active = true;
        addTrail(frame, now);
        if (!recording) return;
        var lap = tracker.accept(frame, System.currentTimeMillis());
        var log = details ? recorder.accept(frame, lap, !continuous) : null;
        if (lap != null) {
            try {
                session.put(lap.number, store.save(lap, log));
                storageError = false;
                revision++;
            } catch (IOException error) {
                report(error);
            }
        }
    }

    private void rewind(Telemetry point) throws IOException {
        LapLog restored = null;
        if (point.lap < last.lap) {
            var undone = session.tailMap(point.lap, false);
            if (!undone.isEmpty()) {
                restored = details ? store.log(undone.get(point.lap + 1)) : null;
                store.remove(undone.values().stream().map(lap -> lap.id).toList());
                undone.clear();
                revision++;
            }
        }
        tracker.rewind(point);
        if (details) recorder.rewind(point, restored);
    }

    private void reset() {
        tracker.reset();
        recorder.reset();
        session.clear();
    }

    private void addTrail(Telemetry frame, long now) {
        if (now - sampled >= 42 || trail.isEmpty()) {
            if (trail.size() >= 46) trail.removeFirst();
            trail.add(new float[]{frame.lateral, frame.longitudinal});
            sampled = now;
        }
    }

    synchronized View view() {
        long now = clock();
        boolean live = live(now);
        return new View(last, live, live && now - seen < SLIP_MS && last.hasTireSlip(),
                !live && now - invalid < LIVE_MS && invalid >= 0 ? invalidSize : 0,
                revision, storageError, recording, details, new ArrayList<>(trail));
    }

    private boolean live(long now) { return active && now - seen < LIVE_MS; }
    static long clock() { return System.nanoTime() / 1_000_000; }

    private void report(IOException error) {
        storageError = true;
        System.err.println("Lap storage: " + error.getMessage());
    }

    record View(Telemetry frame, boolean live, boolean slip, int invalid, int revision,
                boolean storageError, boolean recording, boolean details, List<float[]> trail) {}
}
