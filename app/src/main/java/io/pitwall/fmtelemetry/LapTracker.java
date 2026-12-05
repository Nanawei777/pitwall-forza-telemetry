package io.pitwall.fmtelemetry;

final class LapTracker {
    private Telemetry previous;
    private int furthestLap;
    private int pendingLap = -1;
    private float boundaryTime;
    private float precedingTime;
    private float lastKnownLap;

    void reset() {
        previous = null;
        pendingLap = -1;
    }

    void rewind(Telemetry frame) {
        if (previous != null && frame.lap >= previous.lap) {
            previous = frame;
            return;
        }
        furthestLap = frame.lap;
        pendingLap = -1;
        previous = frame;
        lastKnownLap = frame.lastLap;
    }

    Lap accept(Telemetry frame, long recordedAt) {
        if (!frame.racing || !Float.isFinite(frame.raceTime)) return null;
        if (previous == null || frame.track != previous.track || frame.car != previous.car
                || RaceTimeline.startsNewRace(previous, frame)) {
            furthestLap = frame.lap;
            pendingLap = -1;
            previous = frame;
            lastKnownLap = frame.lastLap;
            return null;
        }

        if (frame.lap > furthestLap) {
            pendingLap = frame.lap == previous.lap + 1 ? frame.lap : -1;
            boundaryTime = frame.raceTime;
            precedingTime = previous.currentLap;
            furthestLap = frame.lap;
        }
        previous = frame;
        if (frame.lap != pendingLap || frame.raceTime < boundaryTime
                || frame.raceTime - boundaryTime > 1.5f) {
            pendingLap = -1;
            lastKnownLap = frame.lastLap;
            return null;
        }

        // The lap counter may arrive before LastLap. An identical time is credible
        // once the preceding running timer reached roughly that same value.
        boolean changed = frame.lastLap != lastKnownLap;
        boolean nearPreviousTimer = Math.abs(frame.lastLap - precedingTime) < 1.5f;
        if (frame.lastLap > 0 && (changed || nearPreviousTimer)) {
            pendingLap = -1;
            lastKnownLap = frame.lastLap;
            return new Lap(frame.lap, Math.round(frame.lastLap * 1000.0), frame.track,
                    frame.car, recordedAt);
        }
        return null;
    }

    static final class Lap {
        final int number, track, car;
        final long milliseconds, recordedAt, id;
        final int sampleCount;
        final boolean completeLog;

        Lap(int number, long milliseconds, int track, int car, long recordedAt) {
            this(number, milliseconds, track, car, recordedAt, -1, 0, false);
        }

        Lap(int number, long milliseconds, int track, int car, long recordedAt,
                long id, int sampleCount, boolean completeLog) {
            this.number = number;
            this.milliseconds = milliseconds;
            this.track = track;
            this.car = car;
            this.recordedAt = recordedAt;
            this.id = id;
            this.sampleCount = sampleCount;
            this.completeLog = completeLog;
        }
    }
}
