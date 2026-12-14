package io.pitwall.fmtelemetry;

final class RaceTimeline {
    enum Change { WAIT, FORWARD, REWIND, RESTART }

    private Telemetry candidate;
    private Telemetry resumePoint;
    private boolean rewinding;

    void reset() {
        candidate = null;
        resumePoint = null;
        rewinding = false;
    }

    Telemetry resumePoint() {
        return resumePoint;
    }

    Change classify(Telemetry previous, Telemetry frame, boolean continuous) {
        resumePoint = frame;
        if (previous == null || frame.track != previous.track || frame.car != previous.car) {
            reset();
            return Change.RESTART;
        }
        int elapsed = frame.timestamp - previous.timestamp;
        if (elapsed == 0) {
            // The last two packets can share a clock tick while the finish fields change.
            boolean finishUpdate = frame.lap == previous.lap + 1
                    || (frame.lap == previous.lap && frame.lastLap > 0 && frame.lastLap != previous.lastLap);
            if (!finishUpdate || !(frame.raceTime >= previous.raceTime)) return Change.WAIT;
        }

        boolean backwards = frame.lap < previous.lap || (frame.lap == previous.lap
                && frame.currentLap + (rewinding ? .003f : .08f) < previous.currentLap);
        boolean restart = startsNewRace(previous, frame);
        if (!backwards && !restart) {
            if (continuous && elapsed < 0) return Change.WAIT;
            // A late packet from the discarded branch may have a newer timestamp
            // than the landing point. Wait for forward progress near that point.
            if (continuous && rewinding && (frame.lap > previous.lap + 1
                    || (frame.lap > previous.lap && frame.currentLap > .5f)
                    || (frame.lap == previous.lap && frame.currentLap - previous.currentLap > .5f))) {
                return Change.WAIT;
            }
            candidate = null;
            rewinding = false;
            return Change.FORWARD;
        }

        // Two distinct packets on the earlier timeline distinguish a rewind
        // from an isolated out-of-order datagram, even if TimestampMS rolls back.
        if (candidate == null || candidate.lap != frame.lap
                || Math.abs(frame.currentLap - candidate.currentLap) > .5f
                || Math.abs(frame.raceTime - candidate.raceTime) > .5f) {
            candidate = frame;
            if (!rewinding || frame.lap < previous.lap || restart) return Change.WAIT;
        } else if (candidate.timestamp == frame.timestamp) {
            return Change.WAIT;
        }
        if (candidate.currentLap < frame.currentLap) resumePoint = candidate;
        candidate = null;
        rewinding = !restart;
        return restart ? Change.RESTART : Change.REWIND;
    }

    static boolean startsNewRace(Telemetry previous, Telemetry frame) {
        return frame.lap <= 1 && frame.lap <= previous.lap && frame.currentLap < 2
                && frame.raceTime < 2 && frame.raceTime + 20 < previous.raceTime && frame.lastLap <= 0;
    }
}
