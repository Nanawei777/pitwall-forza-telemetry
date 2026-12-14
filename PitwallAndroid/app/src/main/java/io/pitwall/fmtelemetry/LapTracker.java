package io.pitwall.fmtelemetry;

final class LapTracker {
    static final long END_PACKET_TIMEOUT_MS = 5000;
    private static final float FINISH_WINDOW = 1.5f;
    private static final float RESULT_WINDOW = 5f;
    private Telemetry previous, beforeBoundary;
    private int furthestLap;
    private int pendingLap = -1;
    private float boundaryTime;
    private float boundaryLapTime;
    private float lastKnownLap;
    private float crossingTime;
    private boolean adjacentCounter;
    private float earlyResult;
    private float observedCrossing;
    private boolean timerCleared, counterAheadOfTimer;
    private FinishLine finishLine;

    void reset() {
        previous = beforeBoundary = null;
        pendingLap = -1;
        earlyResult = 0;
        observedCrossing = 0;
        timerCleared = counterAheadOfTimer = false;
        finishLine = null;
    }

    void rewind(Telemetry frame) {
        beforeBoundary = null;
        earlyResult = 0;
        observedCrossing = 0;
        timerCleared = counterAheadOfTimer = false;
        if (previous != null && frame.lap >= previous.lap && frame.lap >= furthestLap) {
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
            reset();
            previous = frame;
            lastKnownLap = frame.lastLap > 0 ? frame.lastLap : 0;
            return null;
        }

        timerCleared = false;
        if (delayedTimerReset(frame) || frame.raceTime - boundaryTime > RESULT_WINDOW) {
            counterAheadOfTimer = false;
        }
        if (frame.lap > furthestLap) boundary(frame);
        else if (frame.lap == furthestLap && pendingLap < 0) {
            if (newResultNearTimer(frame, previous.currentLap)) earlyResult = frame.lastLap;
            if (frame.currentLap > earlyResult + FINISH_WINDOW) earlyResult = 0;
            if (earlyResult == 0 && newBest(frame)) earlyResult = frame.bestLap;
            observeCrossing(frame);
        }
        previous = frame;
        if (pendingLap >= 0 && frame.lap == pendingLap && frame.raceTime >= boundaryTime) {
            if (frame.raceTime - boundaryTime <= RESULT_WINDOW) return official(frame, recordedAt);
            return finishWithoutResult(recordedAt);
        }
        if (pendingLap >= 0 && frame.lap > pendingLap) {
            pendingLap = -1;
        }
        // A transient zero or missing field must not make the old time look like a new result.
        if (earlyResult == 0 && frame.lastLap > 0) lastKnownLap = frame.lastLap;
        return null;
    }

    static boolean resultPacket(Telemetry frame) {
        // Sometimes the game clears all identity and clock fields one tick before IsRaceOn.
        return !frame.racing || (frame.car <= 0 && frame.track <= 0 && frame.lap == 0
                && frame.currentLap == 0 && frame.raceTime == 0);
    }

    // Some results retain the selected car and IsRaceOn, but clear the clocks
    // or reset the counter before LastLap arrives. Never feed that into rewind.
    boolean settling(Telemetry frame) {
        if (previous == null || previous.currentLap <= FINISH_WINDOW
                || !compatibleEndPacket(frame)) return false;
        boolean zeroClocks = frame.raceTime == 0 && frame.currentLap == 0;
        boolean resetCounter = previous.lap > 0 && frame.lap == 0
                && (frame.currentLap < .35f || newResultNearTimer(frame, previous.currentLap));
        return zeroClocks || resetCounter;
    }

    boolean officialReady() {
        return earlyResult > 0 && previous != null && previous.lap == furthestLap && pendingLap < 0;
    }

    boolean awaitingResult() {
        return pendingLap >= 0 || observedCrossing > 0;
    }

    Lap finishPacket(Telemetry frame, long recordedAt) {
        if (previous == null || !(resultPacket(frame) || settling(frame)) || !compatibleEndPacket(frame)) return null;
        boolean ordinaryClocks = nearSessionEnd(frame);
        if (pendingLap >= 0) {
            if (frame.lap != 0 && frame.lap != pendingLap && frame.lap + 1 != pendingLap) return null;
            float expected = crossingTime > 0 ? crossingTime : boundaryLapTime;
            if (newResultNearTimer(frame, expected)) return close(pendingLap, frame.lastLap, recordedAt, false);
            if (ordinaryClocks && frame.lap == pendingLap) return official(frame, recordedAt);
            return null;
        }
        if (previous.lap != furthestLap || (frame.lap != 0 && frame.lap != previous.lap
                && frame.lap != previous.lap + 1)) return null;
        if (newResultNearTimer(frame, previous.currentLap)) {
            return close(previous.lap + 1, frame.lastLap, recordedAt, false);
        }
        if (frame.lap == previous.lap + 1 && (ordinaryClocks || (frame.currentLap >= 0 && frame.currentLap < .35f))) {
            boundary(frame);
            adjacentCounter = boundaryLapTime > FINISH_WINDOW;
            return official(frame, recordedAt);
        }
        if (ordinaryClocks && frame.lap == previous.lap) observeCrossing(frame);
        // A new personal best is also a timed result, but only with a matching
        // finishing clock. A cleared timer or an unchanged BestLap proves nothing.
        if (newBest(frame)) return close(previous.lap + 1, frame.bestLap, recordedAt, false);
        return null;
    }

    boolean delayedTimerReset(Telemetry frame) {
        if (!counterAheadOfTimer || !nearSessionEnd(frame) || frame.lap != previous.lap) return false;
        float sinceBoundary = frame.raceTime - boundaryTime;
        return sinceBoundary >= 0 && sinceBoundary <= RESULT_WINDOW
                && frame.currentLap >= 0 && frame.currentLap <= sinceBoundary + FINISH_WINDOW
                && previous.currentLap > frame.currentLap + FINISH_WINDOW;
    }

    boolean observeFinishReset(Telemetry frame) {
        // A result or line crossing can arrive before the lap counter and look like a rewind.
        if (previous == null || !nearSessionEnd(frame) || frame.lap != previous.lap
                || pendingLap >= 0 || delayedTimerReset(frame)
                || !(frame.currentLap >= 0 && frame.currentLap < (timerCleared ? FINISH_WINDOW : .35f))
                || !(previous.currentLap > FINISH_WINDOW)) return false;
        if (frame.lap + 1 == furthestLap) {
            return Math.abs(frame.lastLap - lastKnownLap) < .001f
                    || (finishLine != null && finishLine.crossing(previous, frame) > 0);
        }
        if (frame.lap != furthestLap) return false;
        // Preserve the old timer and log while the counter/result catches up. A timer
        // reset alone is never sufficient evidence to save a lap.
        timerCleared = true;
        if (newResultNearTimer(frame, previous.currentLap)) earlyResult = frame.lastLap;
        else if (newBest(frame)) earlyResult = frame.bestLap;
        observeCrossing(frame);
        return true;
    }

    private boolean compatibleEndPacket(Telemetry frame) {
        if ((frame.track > 0 && frame.track != previous.track) || (frame.car > 0 && frame.car != previous.car)) {
            return false;
        }
        // The results screen can clear the clocks and identity while still sending LastLap.
        // Keep rejecting backwards game clocks on a populated packet.
        return (frame.timestamp == 0 || frame.timestamp - previous.timestamp >= 0)
                && (!Float.isFinite(frame.raceTime) || frame.raceTime == 0
                    || (frame.raceTime >= previous.raceTime && frame.raceTime - previous.raceTime <= RESULT_WINDOW));
    }

    private boolean nearSessionEnd(Telemetry frame) {
        return previous != null && frame.track == previous.track && frame.car == previous.car
                && frame.timestamp - previous.timestamp >= 0 && Float.isFinite(frame.raceTime)
                && frame.raceTime >= previous.raceTime && frame.raceTime - previous.raceTime <= FINISH_WINDOW;
    }

    Lap finishWithoutResult(long recordedAt) {
        if (previous == null) return null;
        // An updated LastLap can precede the lap counter in the final racing packet.
        if (earlyResult > 0 && previous.lap == furthestLap) {
            return close(pendingLap >= 0 ? pendingLap : previous.lap + 1, earlyResult, recordedAt, false);
        }
        if (pendingLap < 0) {
            return observedCrossing > 0 && previous.lap == furthestLap
                    ? close(previous.lap + 1, observedCrossing, recordedAt, true) : null;
        }
        if (crossingTime > 0) return close(pendingLap, crossingTime, recordedAt, true);
        if (adjacentCounter) return close(pendingLap, boundaryLapTime, recordedAt, true);
        pendingLap = -1;
        return null;
    }

    private void boundary(Telemetry frame) {
        beforeBoundary = previous;
        pendingLap = frame.lap == previous.lap + 1 ? frame.lap : -1;
        boundaryTime = frame.raceTime;
        boundaryLapTime = previous.currentLap;
        furthestLap = frame.lap;
        float elapsed = frame.raceTime - previous.raceTime;
        adjacentCounter = pendingLap >= 0 && boundaryLapTime > FINISH_WINDOW
                && elapsed >= 0 && elapsed <= FINISH_WINDOW;
        counterAheadOfTimer = adjacentCounter && frame.currentLap > FINISH_WINDOW;
        // Only interpolate a lap when both timers bracket the observed counter change.
        crossingTime = adjacentCounter && frame.currentLap >= 0 && frame.currentLap <= elapsed + .05f
                ? boundaryLapTime + Math.max(0, elapsed - frame.currentLap) : 0;
        if (pendingLap >= 0 && crossingTime == 0) crossingTime = observedCrossing;
        if (pendingLap < 0) earlyResult = 0;
        observedCrossing = 0;
        if (frame.racing && crossingTime > 0 && frame.currentLap <= elapsed + .05f) {
            FinishLine observed = FinishLine.between(previous, frame, elapsed);
            if (observed != null) finishLine = observed;
        }
    }

    private void observeCrossing(Telemetry frame) {
        // Hold a verified crossing through the post-race coast, until a result, rewind or restart.
        if (finishLine == null || observedCrossing > 0 || frame.lap != previous.lap
                || !(previous.currentLap > Math.max(10, lastKnownLap * .6f))) return;
        observedCrossing = finishLine.crossing(previous, frame);
    }

    private boolean newBest(Telemetry frame) {
        return frame.bestLap > FINISH_WINDOW && Float.isFinite(previous.bestLap)
                && (previous.bestLap == 0 || frame.bestLap < previous.bestLap)
                && Math.abs(frame.bestLap - previous.currentLap) < .55f
                && frame.bestLap != lastKnownLap;
    }

    private boolean newResultNearTimer(Telemetry frame, float timer) {
        return frame.lastLap > FINISH_WINDOW && frame.lastLap != lastKnownLap
                && Math.abs(frame.lastLap - timer) < FINISH_WINDOW;
    }

    private Lap official(Telemetry frame, long recordedAt) {
        // If the old LastLap value is still present, wait for the official update
        // unless the observed finish clocks independently agree to the millisecond.
        boolean changed = frame.lastLap != lastKnownLap;
        boolean sameTime = crossingTime > 0 && Math.abs(frame.lastLap - crossingTime) < .001f;
        if (Float.isFinite(frame.lastLap) && frame.lastLap > 0 && (changed || sameTime)) {
            return close(frame.lap, frame.lastLap, recordedAt, false);
        }
        if (earlyResult > 0) return close(frame.lap, earlyResult, recordedAt, false);
        return null;
    }

    private Lap close(int number, float duration, long recordedAt, boolean estimated) {
        furthestLap = Math.max(furthestLap, number);
        pendingLap = -1;
        earlyResult = 0;
        observedCrossing = 0;
        lastKnownLap = duration;
        // A delayed LastLap or the first packet of the next lap can contain different setup data.
        Telemetry source = beforeBoundary != null && beforeBoundary.lap + 1 == number ? beforeBoundary : previous;
        beforeBoundary = null;
        return new Lap(number, Math.round(duration * 1000.0), source.track, source.car,
                recordedAt, -1, 0, false, estimated, source.carClass, source.pi);
    }

    private static final class FinishLine {
        final float x, y, z, nx, nz;

        private FinishLine(float x, float y, float z, float nx, float nz) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.nx = nx;
            this.nz = nz;
        }

        static FinishLine between(Telemetry from, Telemetry to, float elapsed) {
            float dx = to.positionX - from.positionX, dz = to.positionZ - from.positionZ;
            float length = (float) Math.hypot(dx, dz);
            if (!(elapsed > 0 && elapsed <= .55f && length >= .2f && length < 40)) return null;
            float fraction = Math.max(0, 1 - to.currentLap / elapsed);
            return new FinishLine(from.positionX + dx * fraction,
                    from.positionY + (to.positionY - from.positionY) * fraction, from.positionZ + dz * fraction,
                    dx / length, dz / length);
        }

        float crossing(Telemetry from, Telemetry to) {
            float before = (from.positionX - x) * nx + (from.positionZ - z) * nz;
            float after = (to.positionX - x) * nx + (to.positionZ - z) * nz;
            float elapsed = to.raceTime - from.raceTime;
            double step = Math.hypot(to.positionX - from.positionX, to.positionZ - from.positionZ);
            if (!(elapsed > 0 && elapsed <= .75f && before < 0 && after >= 0
                    && step < 55 && after - before >= Math.max(.2, .5 * step))) return 0;
            float fraction = -before / (after - before);
            float px = from.positionX + (to.positionX - from.positionX) * fraction;
            float py = from.positionY + (to.positionY - from.positionY) * fraction;
            float pz = from.positionZ + (to.positionZ - from.positionZ) * fraction;
            float sideways = (pz - z) * nx - (px - x) * nz;
            return Math.abs(sideways) < 22 && Math.abs(py - y) < 6
                    ? from.currentLap + elapsed * fraction : 0;
        }
    }

    static final class Lap {
        final int number, track, car, carClass, pi;
        final long milliseconds, recordedAt, id;
        final int sampleCount;
        final boolean completeLog;
        final boolean estimated;

        Lap(int number, long milliseconds, int track, int car, long recordedAt) {
            this(number, milliseconds, track, car, recordedAt, -1, 0, false);
        }

        Lap(int number, long milliseconds, int track, int car, long recordedAt,
                long id, int sampleCount, boolean completeLog) {
            this(number, milliseconds, track, car, recordedAt, id, sampleCount, completeLog, false);
        }

        Lap(int number, long milliseconds, int track, int car, long recordedAt,
                long id, int sampleCount, boolean completeLog, boolean estimated) {
            this(number, milliseconds, track, car, recordedAt, id, sampleCount, completeLog, estimated, -1, -1);
        }

        Lap(int number, long milliseconds, int track, int car, long recordedAt,
                long id, int sampleCount, boolean completeLog, boolean estimated, int carClass, int pi) {
            this.carClass = carClass;
            this.pi = pi;
            this.number = number;
            this.milliseconds = milliseconds;
            this.track = track;
            this.car = car;
            this.recordedAt = recordedAt;
            this.id = id;
            this.sampleCount = sampleCount;
            this.completeLog = completeLog;
            this.estimated = estimated;
        }
    }
}
