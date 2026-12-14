package io.pitwall.fmtelemetry;

import android.database.sqlite.SQLiteException;
import android.os.SystemClock;
import android.util.Log;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

final class DriveState implements Receiver.Listener {
    private static final long LIVE_TIMEOUT_MS = 1600;
    private static final long SLIP_TIMEOUT_MS = 150;
    static final long TRACE_DURATION_MS = 2100;
    private static final int TRACE_SAMPLES = 60;
    private final LapStore store;
    private final Runnable onSlipChanged;
    private final LapTracker tracker = new LapTracker();
    private final LapLog.Recorder lapRecorder = new LapLog.Recorder();
    private final RaceTimeline timeline = new RaceTimeline();
    private final NavigableMap<Integer, LapTracker.Lap> sessionLaps = new TreeMap<>();
    private final LapTracker demoTracker = new LapTracker();
    private final ArrayDeque<LapTracker.Lap> demoLaps = new ArrayDeque<>();
    private final ArrayDeque<Point> trace = new ArrayDeque<>();
    private Receiver receiver;
    private Telemetry latest;
    private long lastSeen = -1, lastFrameAt = -1, lastSample = -1, invalidAt = -1, demoStart;
    private int invalidSize, revision;
    private long waitingSince = -1;
    private String socketError;
    private boolean listening, raceActive, demo, record, recordDetails;
    private boolean storageError;

    DriveState(LapStore store, boolean record, boolean recordDetails, Runnable onSlipChanged) {
        this.store = store;
        this.record = record;
        this.recordDetails = recordDetails;
        this.onSlipChanged = onSlipChanged;
    }

    synchronized void listen(int port,int game) {
        stop();
        receiver = new Receiver(port, this, game);
        receiver.start();
    }

    synchronized void startDemo() {
        stop();
        demoStart = SystemClock.elapsedRealtime();
        demo = true;
        demoTracker.reset();
        demoLaps.clear();
        demoLaps.add(new LapTracker.Lap(2, 75467, Demo.TRACK, Demo.CAR, 0));
        demoLaps.add(new LapTracker.Lap(1, 76829, Demo.TRACK, Demo.CAR, 0));
        revision++;
    }

    synchronized void stop() {
        if (receiver != null) receiver.close();
        receiver = null;
        finishPendingLap();
        demo = false;
        latest = null;
        lastSeen = -1;
        lastFrameAt = -1;
        invalidAt = -1;
        socketError = null;
        listening = false;
        raceActive = false;
        resetTrace();
        timeline.reset();
        resetRecording();
    }

    synchronized void record(boolean enabled) {
        record = enabled;
        resetRecording();
        demoTracker.reset();
    }

    synchronized void recordDetails(boolean enabled) {
        recordDetails = enabled;
        lapRecorder.reset();
    }

    private void resetRecording() {
        waitingSince = -1;
        tracker.reset();
        lapRecorder.reset();
        sessionLaps.clear();
    }

    @Override public synchronized void onListening(Receiver source) {
        if (source == receiver) listening = true;
    }

    @Override public synchronized void onError(Receiver source, String error) {
        if (source != receiver) return;
        boolean wasSlipping = currentSlip();
        socketError = error == null ? "" : error;
        listening = false;
        raceActive = false;
        if (wasSlipping) onSlipChanged.run();
    }

    @Override public synchronized void onPacket(Receiver source, Telemetry frame, int bytes) {
        if (source != receiver) return;
        long now = SystemClock.elapsedRealtime();
        if (frame == null) {
            invalidAt = now;
            invalidSize = bytes;
            return;
        }
        boolean wasSlipping = currentSlip();
        if (LapTracker.resultPacket(frame) || (record && tracker.settling(frame))) {
            lastSeen = now;
            raceActive = false;
            if (wasSlipping) onSlipChanged.run();
            if (record && lastFrameAt >= 0 && now - lastFrameAt <= LapTracker.END_PACKET_TIMEOUT_MS) {
                LapTracker.Lap finished = tracker.finishPacket(frame, System.currentTimeMillis());
                saveLap(finished, recordDetails ? lapRecorder.completed(finished) : null);
            }
            finishAfterSilence(now);
            return;
        }

        if (record && tracker.observeFinishReset(frame)) {
            if (tracker.officialReady()) finishPendingLap();
            else finishAfterSilence(now);
            return;
        }
        boolean continuous = raceActive && now - lastSeen < LIVE_TIMEOUT_MS;
        boolean timerCaughtUp = record && tracker.delayedTimerReset(frame);
        if (timerCaughtUp) timeline.reset();
        RaceTimeline.Change change = timerCaughtUp ? RaceTimeline.Change.FORWARD
                : timeline.classify(latest, frame, continuous);
        if (change == RaceTimeline.Change.WAIT) {
            finishAfterSilence(now);
            return;
        }
        if (change == RaceTimeline.Change.RESTART) {
            finishPendingLap();
            resetRecording();
        }
        if (change == RaceTimeline.Change.REWIND && record) {
            try {
                rewind(timeline.resumePoint());
            } catch (SQLiteException error) {
                storageError = true;
                Log.e("Pitwall", "Rewound laps could not be updated", error);
                return;
            }
        }
        if (!continuous || change != RaceTimeline.Change.FORWARD) resetTrace();
        boolean slipHadTimedOut = now - lastSeen >= SLIP_TIMEOUT_MS;
        lastSeen = now;
        raceActive = true;
        updateFrame(frame, now);
        boolean slipping = frame.hasTireSlip();
        if (slipping != wasSlipping || (slipping && slipHadTimedOut)) onSlipChanged.run();
        if (!record) return;
        LapTracker.Lap lap = tracker.accept(frame, System.currentTimeMillis());
        LapLog log = recordDetails ? lapRecorder.accept(frame, lap, !continuous) : null;
        saveLap(lap, log);
        if (tracker.officialReady()) finishPendingLap();
        // Post-race autopilot may keep transmitting forever, without a new lap.
        if (!tracker.awaitingResult()) waitingSince = -1;
        else if (waitingSince < 0) waitingSince = now;
        else if (now - waitingSince >= LapTracker.END_PACKET_TIMEOUT_MS) finishPendingLap();
    }

    @Override public synchronized void onIdle(Receiver source) {
        if (source == receiver) finishAfterSilence(SystemClock.elapsedRealtime());
    }

    private void finishAfterSilence(long now) {
        // Freezing the display is independent from the deadline for the official result.
        if (lastFrameAt >= 0 && now - lastFrameAt >= LapTracker.END_PACKET_TIMEOUT_MS) finishPendingLap();
    }

    private void finishPendingLap() {
        waitingSince = -1;
        if (!record) return;
        LapTracker.Lap finished = tracker.finishWithoutResult(System.currentTimeMillis());
        saveLap(finished, recordDetails ? lapRecorder.completed(finished) : null);
    }

    private void saveLap(LapTracker.Lap lap, LapLog log) {
        if (lap == null) return;
        try {
            sessionLaps.put(lap.number, store.save(lap, log));
            storageError = false;
            revision++;
        } catch (SQLiteException | IOException error) {
            storageError = true;
            Log.e("Pitwall", "Lap could not be saved", error);
        }
    }

    private void rewind(Telemetry frame) {
        LapLog restored = null;
        if (sessionLaps.higherKey(frame.lap) != null) {
            NavigableMap<Integer, LapTracker.Lap> undone = sessionLaps.tailMap(frame.lap, false);
            if (!undone.isEmpty()) {
                LapTracker.Lap restore = recordDetails ? undone.get(frame.lap + 1) : null;
                restored = store.undoLaps(new ArrayList<>(undone.values()), restore);
                undone.clear();
                storageError = false;
                revision++;
            }
        }
        tracker.rewind(frame);
        waitingSince = -1;
        if (recordDetails) lapRecorder.rewind(frame, restored);
    }

    synchronized Snapshot snapshot(boolean showTrace) {
        long now = SystemClock.elapsedRealtime();
        if (demo) {
            updateFrame(Demo.frame(now - demoStart), now);
            LapTracker.Lap lap = record ? demoTracker.accept(latest, 0) : null;
            if (lap != null) {
                demoLaps.addFirst(lap);
                revision++;
            }
        }
        if (demo) return view(showTrace, "演示数据", true, false);
        if (socketError != null) {
            return view(showTrace, "监听失败，请检查端口", false, true);
        }
        if (lastSeen >= 0 && now - lastSeen < LIVE_TIMEOUT_MS) {
            if (!raceActive) {
                return view(showTrace, latest == null ? "已连接 · 等待上赛道" : "比赛暂停或已离开赛道",
                        true, true);
            }
            return view(showTrace, storageError ? "实时接收 · 圈速保存失败" : "实时接收", true, false);
        }
        if (invalidAt >= 0 && now - invalidAt < LIVE_TIMEOUT_MS) {
            String status = invalidSize == 324 || invalidSize == 311 || invalidSize == 331 ? "数据格式不符，请在设置中更换游戏" : invalidSize == 232 ? "收到 Sled 数据，请选择 Dash"
                    : "收到不支持的数据包 · " + invalidSize + " 字节";
            return view(showTrace, status, false, true);
        }
        String status = latest != null ? "遥测中断" : listening ? "等待游戏数据" : "正在启动监听";
        return view(showTrace, status, false, true);
    }

    private Snapshot view(boolean showTrace, String status, boolean connected, boolean hold) {
        boolean frozen = hold && latest != null;
        return new Snapshot(latest, trace(showTrace), lastFrameAt,
                frozen ? "已冻结 · " + status : status, connected, frozen, revision);
    }

    synchronized List<LapTracker.Lap> demoHistory() {
        return new ArrayList<>(demoLaps);
    }

    synchronized boolean liveTireSlip() {
        if (demo) return latest != null && latest.hasTireSlip();
        return SystemClock.elapsedRealtime() - lastSeen < SLIP_TIMEOUT_MS && currentSlip();
    }

    private boolean currentSlip() {
        return raceActive && latest != null && latest.hasTireSlip();
    }

    private void updateFrame(Telemetry frame, long now) {
        latest = frame;
        lastFrameAt = now;
        while (!trace.isEmpty() && now - trace.getFirst().when > TRACE_DURATION_MS) {
            trace.removeFirst();
        }
        if (now - lastSample < 32 || !Float.isFinite(frame.lateral)
                || !Float.isFinite(frame.longitudinal)) return;
        trace.addLast(new Point(frame.lateral, frame.longitudinal, now));
        if (trace.size() > TRACE_SAMPLES) trace.removeFirst();
        lastSample = now;
    }

    private void resetTrace() {
        trace.clear();
        lastSample = -1;
    }

    private Point[] trace(boolean visible) {
        return visible ? trace.toArray(new Point[0]) : new Point[0];
    }

    static final class Point {
        final float x, y;
        final long when;

        Point(float x, float y, long when) {
            this.x = x;
            this.y = y;
            this.when = when;
        }
    }

    static final class Snapshot {
        final Telemetry frame;
        final Point[] trace;
        final long traceTime;
        final String status;
        final boolean connected, frozen;
        final int revision;

        Snapshot(Telemetry frame, Point[] trace, long traceTime, String status, boolean connected,
                boolean frozen, int revision) {
            this.frame = frame;
            this.trace = trace;
            this.traceTime = traceTime;
            this.status = status;
            this.connected = connected;
            this.frozen = frozen;
            this.revision = revision;
        }
    }
}
