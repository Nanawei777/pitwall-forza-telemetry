package io.pitwall.fmtelemetry;

final class LapPlayback {
    final LapLog lap;
    final float end;
    float time, x, z;
    int index;

    LapPlayback(LapLog lap) {
        this.lap = lap;
        end = lap.values[lap.values.length - 1][LapLog.TIME];
        seek(lap.values[0][LapLog.TIME]);
    }

    void seek(float seconds) {
        time = LapViewport.clamp(seconds, lap.values[0][LapLog.TIME], end);
        int low = 0, high = lap.values.length - 1;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (lap.values[middle][LapLog.TIME] <= time) low = middle;
            else high = middle - 1;
        }
        index = low;
        float[] sample = lap.values[index];
        x = sample[LapLog.X];
        z = sample[LapLog.Z];
        if (index + 1 >= lap.values.length || lap.hasGap(index, index + 1)) return;
        float[] next = lap.values[index + 1];
        float span = next[LapLog.TIME] - sample[LapLog.TIME];
        if (!(span > 0) || !Float.isFinite(next[LapLog.X]) || !Float.isFinite(next[LapLog.Z])) return;
        float fraction = (time - sample[LapLog.TIME]) / span;
        x += (next[LapLog.X] - x) * fraction;
        z += (next[LapLog.Z] - z) * fraction;
    }

    boolean positionAvailable() { return Float.isFinite(x) && Float.isFinite(z); }
}
