package io.pitwall.fmtelemetry;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

public final class TelemetryCheck {
    private static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    private static ByteBuffer dash(int lap, float raceTime, float currentLap, float lastLap) {
        ByteBuffer data = ByteBuffer.allocate(331).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0, 1).putInt(4, Math.round(raceTime * 1000));
        data.putFloat(8, 8200).putFloat(16, 6125).putFloat(20, -9.80665f).putFloat(28, 19.6133f);
        data.putInt(212, 30).putFloat(244, 50).putFloat(248, 203000).putFloat(276, .62f);
        data.putFloat(284, 83.123f).putFloat(288, lastLap).putFloat(292, currentLap);
        data.putFloat(296, raceTime).putShort(300, (short) lap);
        data.put(303, (byte) 255).put(307, (byte) 4).put(308, (byte) -128).putInt(327, 59);
        for (int i = 0; i < 4; i++) {
            data.putFloat(256 + 4 * i, 176 + 18 * i);
            data.putFloat(311 + 4 * i, i * .25f);
            data.putFloat(180 + i * 4, .8f + i * .1f);
        }
        data.putInt(120, 1);
        return data;
    }

    private static Telemetry frame(int lap, float raceTime, float currentLap, float lastLap) {
        return Telemetry.decode(dash(lap, raceTime, currentLap, lastLap).array(), 331);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--track-layout-pack")) {
            try (InputStream stream = Files.newInputStream(Paths.get(args[1]))) {
                Map<Integer, TrackLayout> layouts = TrackLayoutPack.read(stream);
                System.out.println("Bundling " + layouts.size() + " calibrated layouts: " + layouts.keySet());
            }
            return;
        }
        byte[] data = dash(3, 300, 12, 87).array();
        Telemetry frame = Telemetry.decode(data, data.length);
        check(frame.racing && frame.lap == 3 && frame.track == 59 && frame.car == 30, "FM8 identity");
        check(frame.speed == 180 && frame.power == 203 && frame.rpm == 6125, "speed/power/RPM");
        check(frame.lateral == 1 && frame.longitudinal == -2, "driver-load G units and signs");
        check(Math.abs(frame.totalG() - Math.sqrt(5)) < 0.00001, "planar total G");
        check(frame.steering == -128 && frame.throttle == 255 && frame.gear == 4, "input bytes");
        for (int wheel = 0; wheel < 4; wheel++) {
            check(frame.wheels[wheel].temperature == 80 + 10 * wheel, "FL/FR/RL/RR temperature");
            check(frame.wheels[wheel].wear == wheel * .25f, "FL/FR/RL/RR wear");
            check(frame.wheels[wheel].treadRemaining() == 1 - wheel * .25f, "remaining tread");
            check(frame.wheels[wheel].isSlipping() == (wheel == 3), "combined slip threshold");
            check(frame.wheels[wheel].onKerb == (wheel == 1), "four-wheel kerb position");
        }
        check(frame.hasTireSlip(), "single wheel triggers slip");
        ByteBuffer slipProbe = dash(3, 300, 12, 87);
        slipProbe.putFloat(192, .99f).putFloat(311, 1f);
        Telemetry recovered = Telemetry.decode(slipProbe.array(), slipProbe.capacity());
        check(!recovered.hasTireSlip(), "all wheels recovered");
        check(recovered.wheels[0].treadRemaining() == 0, "worn tire has no tread remaining");
        slipProbe.putFloat(180, -1.2f);
        check(Telemetry.decode(slipProbe.array(), slipProbe.capacity()).hasTireSlip(), "negative slip");
        Telemetry legacy = Telemetry.decode(data, 311);
        check(legacy.track == Telemetry.UNKNOWN_TRACK && Float.isNaN(legacy.wheels[0].wear),
                "legacy Dash tail unavailable");
        check(Float.isNaN(legacy.wheels[0].treadRemaining()), "missing tread stays unknown");
        check(Telemetry.decode(data, 232) == null && Telemetry.decode(data, 324) == null
                && Telemetry.decode(new byte[8], 331) == null, "unsupported and truncated packets");
        check(Demo.frame(65000).lap == 3, "demo increments its lap");

        LapTracker tracker = new LapTracker();
        check(tracker.accept(frame(1, 95, 12, 83), 0) == null, "no synthetic history on joining");
        tracker.accept(frame(1, 169.9f, 86.9f, 83), 0);
        check(tracker.accept(frame(2, 170, .01f, 83), 0) == null, "wait for updated LastLap");
        LapTracker.Lap lap = tracker.accept(frame(2, 170.1f, .1f, 87.123f), 123);
        check(lap != null && lap.number == 2 && lap.milliseconds == 87123
                && lap.recordedAt == 123, "one completed lap");
        check(tracker.accept(frame(2, 171, 1, 87.123f), 0) == null, "no repeated lap");
        tracker.accept(frame(1, 168, 85, 83), 0);
        check(tracker.accept(frame(2, 170, .01f, 87.123f), 0) == null, "no duplicate after rewind");
        check(tracker.accept(frame(4, 340, 2, 80), 0) == null, "do not invent skipped laps");
        check(tracker.accept(frame(0, 1, 1, 0), 0) == null, "reset at a new race");
        check(tracker.accept(frame(1, 80, .01f, 80), 0) != null, "record after restart");

        verifyLogs();
        verifyTimeline();
        verifyPause();
        verifyRewind();
        verifyCurveViewport();
        verifyTrackLayout();
        verifyTrackLayoutPack();
        verifyMapAlignment();
        verifyStartAlignment();
        verifyPlayback();
        if (args.length > 0) {
            Path assets = Paths.get(args[0]);
            if (Files.isRegularFile(assets.resolve("0.bin"))) verifyTrackMaps(assets);
            verifyRealWidths(assets.resolveSibling("real-track-widths"));
        }
        verifyUdp(data);
        System.out.println("Telemetry checks passed: Dash, kerb flags, laps, pause and rewind, chart zoom, track alignment, replay, and UDP.");
    }

    private static void verifyRealWidths(Path directory) throws Exception {
        for (int track : new int[]{21, 33, 250, 540, 860}) {
            TrackMap map = TrackMap.readRealWidths(Files.newInputStream(directory.resolve(track + ".csv")));
            check(map.realReference() && map.measured() && !map.worldCoordinates && map.contours.length == 2,
                    "reference asset includes both road edges for track " + track);
            float[] guide = map.guide();
            check(guide.length >= 1500, "reference data samples the entire layout");
            TrackMap.Section start = map.nearestSection(guide[0], guide[1]);
            check(start != null && start.width() > 5 && start.width() < 25,
                    "reference width is available before alignment");
            MapAlignment stretch = new MapAlignment(1.2, 0, 200, 0, -1.2, 300);
            TrackMap placed = map.align(stretch);
            TrackMap.Section transformed = placed.nearestSection((float) stretch.x(guide[0], guide[1]),
                    (float) stretch.z(guide[0], guide[1]));
            check(placed.worldCoordinates && placed.realReference() && transformed != null
                    && Math.abs(start.width() - transformed.width()) < .05f,
                    "the original width and reference source survive alignment");
        }

        TrackMap bathurst = TrackMap.readRealWidths(Files.newInputStream(directory.resolve("540.csv")));
        float[] guide = bathurst.guide();
        TrackMap.Section narrow = bathurst.nearestSection(guide[1200], guide[1201]);
        TrackMap.Section wide = bathurst.nearestSection(guide[2], guide[3]);
        check(narrow != null && wide != null && Math.abs(narrow.width() - wide.width()) > 1,
                "Bathurst widths change by segment");
        MapAlignment rotation = new MapAlignment(.8, -.6, 190, .6, .8, -260);
        LapLog lap = referenceLap(guide, rotation);
        float[] start = {lap.values[0][LapLog.X], lap.values[0][LapLog.Z]};
        MapAlignment fit = StartMapAlignment.fit(bathurst, lap, start);
        check(fit != null && Math.hypot(fit.x(guide[0], guide[1]) - start[0], fit.z(guide[0], guide[1]) - start[1]) < 6,
                "the imported reference fit follows the starting line");
        LapLog enlarged = referenceLap(guide, new MapAlignment(1.4, 0, 500, 0, 1.4, -300));
        check(StartMapAlignment.fit(bathurst, enlarged,
                new float[]{enlarged.values[0][LapLog.X], enlarged.values[0][LapLog.Z]}) == null,
                "do not overlay surveyed boundaries with implausible scale");
    }

    private static LapLog referenceLap(float[] guide, MapAlignment transform) {
        int count = guide.length / 2;
        float[][] points = new float[count + 1][28];
        for (int i = 0; i <= count; i++) {
            int index = (i % count) * 2;
            points[i][LapLog.TIME] = i * .05f;
            points[i][LapLog.X] = (float) transform.x(guide[index], guide[index + 1]);
            points[i][LapLog.Z] = (float) transform.z(guide[index], guide[index + 1]);
        }
        return new LapLog(points, true);
    }

    private static void verifyTrackLayoutPack() throws Exception {
        TrackLayout calibrated = TrackLayout.calibrate(ring(300, 100, 0, 0, true),
                ring(198, 111, 3, .03f, true));
        Map<Integer, byte[]> layouts = new LinkedHashMap<>();
        layouts.put(37, calibrated.encode());
        layouts.put(38, calibrated.encode());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        TrackLayoutPack.write(output, layouts);
        byte[] bytes = output.toByteArray();
        Map<Integer, TrackLayout> restored = TrackLayoutPack.read(new ByteArrayInputStream(bytes));
        check(restored.keySet().equals(layouts.keySet()), "the pack keeps distinct track ordinals");
        check(Arrays.equals(layouts.get(37), restored.get(37).encode()), "the pack preserves the calibrated boundaries");
        check(Math.abs(restored.get(38).widthAt(107, 1, 0) - 14) < .3f, "the packaged layout preserves widths");

        try {
            TrackLayoutPack.read(new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length - 1)));
            throw new AssertionError("truncated track layout packs must be rejected");
        } catch (IOException expected) {
            // The reader only returns layouts when the complete pack is valid.
        }
    }

    private static void verifyTrackMaps(Path folder) throws Exception {
        int layouts = 0, measured = 0;
        try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.bin")) {
            for (Path file : files) {
                TrackMap map = TrackMap.read(Files.newInputStream(file));
                layouts++;
                if (map.measured()) measured++;
                else check(map.guide() != null && map.guide().length >= 6, "usable route in " + file.getFileName());
            }
        }
        check(layouts == 73 && measured == 17, "all map layouts and supplied width profiles are packaged");
        TrackMap suzuka = TrackMap.read(Files.newInputStream(folder.resolve("37.bin")));
        TrackMap.Section start = suzuka.nearestSection(605.019f, -134.827f);
        check(start != null && start.width() > 12 && start.width() < 14, "Suzuka width uses native X/Z coordinates");
        check(suzuka.nearestSection(70000, 70000) == null, "no local width off the course");
        TrackMap forward = TrackMap.read(Files.newInputStream(folder.resolve("68.bin")));
        TrackMap reverse = TrackMap.read(Files.newInputStream(folder.resolve("70.bin")));
        check(Arrays.deepEquals(forward.contours, reverse.contours) && reverse.measured(), "the reverse route reuses the same pavement");
        TrackMap template = TrackMap.read(Files.newInputStream(folder.resolve("510.bin")));
        float[] original = template.guide();
        TrackMap placed = template.align(new MapAlignment(1200, 0, -400, 0, -800, 150));
        check(Math.abs(placed.guide()[0] - (1200 * original[0] - 400)) < .001
                && placed.worldCoordinates && placed.nearestSection(0, 0) == null,
                "schematics align using a centerline without creating measured widths");
        TrackMap barcelona = TrackMap.read(Files.newInputStream(folder.resolve("110.bin")));
        TrackMap.Section straight = barcelona.nearestSection(190, -191);
        check(barcelona.measured() && straight != null && straight.width() > 10 && straight.width() < 15,
                "Barcelona GP uses game-recorded paired edges on the straight");
        TrackMap sprint = TrackMap.read(Files.newInputStream(folder.resolve("34.bin")));
        check(sprint.worldCoordinates && !sprint.measured() && sprint.guide().length > 3000,
                "the Nurburgring Sprint route already uses native coordinates");
        float[] grandEast = TrackMap.read(Files.newInputStream(folder.resolve("996.bin"))).guide();
        float rightmost = 0;
        for (int i = 0; i < grandEast.length; i += 2) rightmost = Math.max(rightmost, grandEast[i]);
        check(rightmost > .9f, "VIR Grand East follows the inner edge of both sides of the layout");
    }

    private static void verifyMapAlignment() {
        List<MapAlignment.PointPair> pairs = Arrays.asList(new MapAlignment.PointPair(.2, .2, 1080, -580),
                new MapAlignment.PointPair(.7, .2, 1280, -530),
                new MapAlignment.PointPair(.3, .8, 1060, -750),
                new MapAlignment.PointPair(.8, .6, 1280, -640));
        MapAlignment alignment = MapAlignment.fit(pairs);
        for (MapAlignment.PointPair pair : pairs) {
            check(alignment.error(pair) < .00001 && Math.abs(alignment.u(pair.x, pair.z) - pair.u) < .00001
                    && Math.abs(alignment.v(pair.x, pair.z) - pair.v) < .00001, "map transform works in both directions");
        }
        check(Math.abs(alignment.flipZ().v(1080, 580) - .2) < .00001, "map transform handles a reversed position axis");
        try {
            MapAlignment.fit(Arrays.asList(pairs.get(0), pairs.get(1), new MapAlignment.PointPair(.8, .2, 1350, -510)));
            throw new AssertionError("collinear map control points should be rejected");
        } catch (IllegalArgumentException expected) {
            // Points on one straight do not determine the remaining axis.
        }
    }

    private static void verifyStartAlignment() throws Exception {
        int count = 240, origin = 57;
        float aspect = 1.52f;
        double rotation = .71;
        double cos = Math.cos(rotation), sin = Math.sin(rotation);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        float[][] log = new float[count + 1][28];
        try (DataOutputStream data = new DataOutputStream(buffer)) {
            data.writeInt(1);
            data.writeBoolean(false);
            data.writeFloat(aspect);
            data.writeInt(2);
            for (int side : new int[]{1, -1}) {
                data.writeInt(count);
                for (int i = 0; i < count; i++) {
                    double angle = 2 * Math.PI * i / count;
                    double radius = .40 + .07 * Math.cos(3 * angle) + .031 * Math.sin(5 * angle);
                    double x = .72 + Math.cos(angle) * (radius + side * .004);
                    double y = .50 + .79 * Math.sin(angle) * (radius + side * .004);
                    data.writeFloat((float) (x / aspect));
                    data.writeFloat((float) y);
                    if (side < 0) continue;
                    int index = Math.floorMod(origin - i, count);
                    x = .72 + Math.cos(angle) * radius;
                    y = .50 + .79 * Math.sin(angle) * radius;
                    log[index][LapLog.X] = (float) (190 + 920 * (cos * x + sin * y));
                    log[index][LapLog.Z] = (float) (-310 + 920 * (sin * x - cos * y));
                    log[index][LapLog.TIME] = index * .2f;
                }
            }
            data.writeInt(0);
        }
        log[count] = log[0].clone();
        log[count][LapLog.TIME] = count * .2f;
        TrackMap map = TrackMap.read(new java.io.ByteArrayInputStream(buffer.toByteArray()));
        LapLog lap = new LapLog(log, true);
        float[] start = lap.startPosition(count * .2f);
        check(start != null && start[0] == log[0][LapLog.X] && start[1] == log[0][LapLog.Z],
                "summarize the start at the lap seam");
        check(new LapLog(log, false).startPosition(count * .2f) == null,
                "partial laps cannot set the start");
        MapAlignment alignment = StartMapAlignment.fit(map, lap, start);
        check(alignment != null, "match a reversed and mirrored full route to its timing line");
        double angle = 2 * Math.PI * origin / count;
        double radius = .40 + .07 * Math.cos(3 * angle) + .031 * Math.sin(5 * angle);
        check(alignment.error(new MapAlignment.PointPair((.72 + Math.cos(angle) * radius) / aspect,
                .50 + .79 * Math.sin(angle) * radius, start[0], start[1])) < 5,
                "find the corresponding timing line in the outline");
        check(StartMapAlignment.fit(map, ring(240, 200, 0, 0, true), new float[]{200, 0}) == null,
                "reject a different layout");
        List<MapAlignment.PointPair> manual = Arrays.asList(new MapAlignment.PointPair(.2, .2, 100, 200),
                new MapAlignment.PointPair(.8, .2, 400, 220), new MapAlignment.PointPair(.2, .8, 90, 550),
                new MapAlignment.PointPair(.8, .8, 389, 577));
        check(MapAlignment.fit(manual, true).error(manual.get(0)) < 1e-7,
                "keep the start fixed when fitting additional landmarks");
    }

    private static void verifyPlayback() {
        float[][] samples = new float[4][28];
        float[] times = {0, .2f, .4f, 2};
        for (int i = 0; i < samples.length; i++) {
            samples[i][LapLog.TIME] = times[i];
            samples[i][LapLog.X] = 10 * times[i];
            samples[i][LapLog.Z] = -10 * times[i];
            samples[i][LapLog.DISTANCE] = 10 * times[i];
            samples[i][LapLog.SPEED] = 36;
        }
        LapPlayback playback = new LapPlayback(new LapLog(samples, false));
        playback.seek(.3f);
        check(playback.index == 1 && Math.abs(playback.x - 3) < .01f && Math.abs(playback.z + 3) < .01f,
                "replay interpolates the vehicle between consecutive samples");
        playback.seek(1);
        check(playback.index == 2 && playback.x == 4, "replay holds the last real position at a missing segment");
        playback.seek(8);
        check(playback.index == 3 && playback.time == 2, "replay stops at the last recorded time");
    }

    private static void verifyTrackLayout() throws Exception {
        LapLog left = ring(300, 100, 0, 0, true);
        LapLog right = ring(198, 111, 3, .03f, true);
        TrackLayout layout = TrackLayout.calibrate(left, right);
        check(layout.closed, "lap boundaries form a closed circuit");
        check(Math.abs(layout.widthAt(107, 1, 0) - 14) < .3f, "wide section is measured from boundary samples");
        check(Math.abs(layout.widthAt(-104, 1, 0) - 8) < .3f, "track width varies by location");
        check(Float.isNaN(layout.widthAt(200, 1, 0)), "no width far from the track");
        check(Float.isNaN(layout.widthAt(107, 23, 0)), "do not match to a nearby overpass in the horizontal view");
        TrackLayout restored = TrackLayout.decode(layout.encode());
        check(restored.closed && restored.widthAt(-104, 1, 0) == layout.widthAt(-104, 1, 0),
                "saved track layout preserves the width");
        TrackLayout open = TrackLayout.calibrate(straightEdge(0), straightEdge(10));
        check(!open.closed && Math.abs(open.widthAt(90, 0, 5) - 10) < .1f,
                "an open layout does not connect the finish back to the start");
        for (LapLog unsuitable : new LapLog[]{left, ring(198, 111, 3, 0, false)}) {
            try {
                TrackLayout.calibrate(left, unsuitable);
                throw new AssertionError("require opposite side laps in the same direction");
            } catch (IllegalArgumentException expected) {
                // A single path or an opposite direction cannot determine these edges.
            }
        }
    }

    private static LapLog straightEdge(float z) {
        float[][] samples = new float[91][27];
        for (int i = 0; i < samples.length; i++) {
            samples[i][LapLog.TIME] = i * .1f;
            samples[i][LapLog.X] = i * 2;
            samples[i][LapLog.Z] = z;
        }
        return new LapLog(samples, true);
    }

    private static LapLog ring(int points, float radius, float variation, float phase, boolean forward) {
        float[][] samples = new float[points + 1][27];
        for (int i = 0; i <= points; i++) {
            double angle = phase + i * Math.PI * 2 / points * (forward ? 1 : -1);
            double localRadius = radius + variation * Math.cos(angle);
            samples[i][LapLog.X] = (float) (localRadius * Math.cos(angle));
            samples[i][LapLog.Y] = 1;
            samples[i][LapLog.Z] = (float) (localRadius * Math.sin(angle));
            samples[i][LapLog.TIME] = i * .1f;
        }
        return new LapLog(samples, true);
    }

    private static void verifyCurveViewport() {
        LapViewport.Curve viewport = new LapViewport.Curve(6400, true);
        viewport.scale(2, .4f, .6f);
        check(viewport.span == 3200 && Math.abs(viewport.at(.6f) - 2560) < .01f,
                "pinch keeps the same sample under its moving center");
        viewport.pan(-.3f);
        check(Math.abs(viewport.start - 1600) < .01f, "drag moves the visible range");
        viewport.pan(-10);
        check(viewport.at(1) == 6400, "drag stops at the end of the lap");
        viewport.reveal(50);
        check(viewport.start == 0 && viewport.span == 3200, "seeking reveals an offscreen sample at the current zoom");
        viewport.scale(1000, .5f, .5f);
        check(viewport.span == 100, "large circuits have a bounded zoom level");
        viewport.reset();
        check(viewport.start == 0 && viewport.span == 6400 && !viewport.zoomed(), "reset shows the whole lap");
        LapViewport.Curve timed = new LapViewport.Curve(6, false);
        timed.scale(1000, .5f, .5f);
        check(timed.span == 1, "logs without distance can be zoomed by time");
        float[] axis = {1, 2, 2, 3, 5};
        check(LapLog.after(axis, 2) == 1 && LapLog.upperBound(axis, 2) == 3,
                "zoom retains all samples with the same distance at an edge");
    }

    private static void verifyLogs() throws Exception {
        LapLog slower = recordLog(5f, 1, 0);
        LapLog faster = recordLog(4f, 1, 0);
        check(slower.complete && faster.complete, "full log is eligible for a comparison");
        check(slower.values[0][LapLog.Y] == 2.5f && slower.values[0][LapLog.THROTTLE] == 100,
                "logged frame positions and inputs");
        check(Math.abs(slower.values[0][LapLog.BRAKE] - 40) < .001f, "logged brake input");
        float[] pedals = slower.values[0].clone();
        check(LapLog.pedal(pedals) == LapLog.Pedal.BRAKE, "brake takes precedence when both are pressed");
        pedals[LapLog.BRAKE] = 0;
        check(LapLog.pedal(pedals) == LapLog.Pedal.THROTTLE, "throttle without brake");
        pedals[LapLog.THROTTLE] = 0;
        check(LapLog.pedal(pedals) == LapLog.Pedal.COAST, "released pedals mean coasting");
        check(slower.values[0][LapLog.TEMP] == 80 && slower.values[0][LapLog.TREAD] == 100,
                "logged wheel values");
        check(LapLog.kerbs(slower.values[0]) == 2, "record which wheel was on the kerb");
        check(slower.length() == 100, "lap-relative distance");
        float[] projection = slower.align(faster);
        check(projection != null && Math.abs(faster.timeAt(projection, 50) - 2) < .01,
                "compare at a shared position");
        LapLog decoded = LapLog.decode(slower.encode(), slower.complete);
        check(decoded.values.length == slower.values.length && decoded.length() == slower.length(),
                "compressed log round trip");
        check(LapLog.kerbs(decoded.values[0]) == 2, "wheel contact survives a log round trip");
        ByteArrayOutputStream legacy = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(legacy))) {
            output.writeInt(1);
            output.writeInt(slower.values.length);
            for (float[] sample : slower.values) {
                for (int field = 0; field < 26; field++) output.writeFloat(sample[field]);
            }
        }
        LapLog old = LapLog.decode(legacy.toByteArray(), true);
        check(old.length() == slower.length() && LapLog.kerbs(old.values[0]) == 0, "open legacy logs without kerb flags");
        check(!recordLog(5f, 3, 0).complete, "middle-of-lap attachment is labelled partial");
        check(slower.align(recordLog(4f, 1, 300)) == null, "unrelated trajectories are not aligned");
    }

    private static void verifyTimeline() {
        RaceTimeline timeline = new RaceTimeline();
        Telemetry latest = frame(4, 104, 4, 5);
        Telemetry outOfOrder = frame(4, 103.8f, 3.8f, 5);
        check(timeline.classify(latest, outOfOrder, true) == RaceTimeline.Change.WAIT,
                "do not rewind on a late datagram");
        check(timeline.classify(latest, outOfOrder, true) == RaceTimeline.Change.WAIT,
                "identical late packet does not confirm rewind");
        check(timeline.classify(latest, frame(4, 104.1f, 4.1f, 5), true) == RaceTimeline.Change.FORWARD,
                "forward data cancels rewind candidate");
        Telemetry landing = frame(4, 102, 2, 5);
        Telemetry continuing = frame(4, 102.05f, 2.05f, 5);
        check(timeline.classify(latest, landing, false) == RaceTimeline.Change.WAIT,
                "wait for evidence even just after a pause");
        check(timeline.classify(latest, continuing, true) == RaceTimeline.Change.REWIND
                && timeline.resumePoint() == landing, "recover the first rewind landing packet");
        check(timeline.classify(continuing, outOfOrder, true) == RaceTimeline.Change.WAIT,
                "reject a late packet from the discarded timeline");
        timeline.reset();
        check(timeline.classify(latest, driveFrame(4, 105000, 102.1f, 2.1f, 5, 21, 0), true)
                == RaceTimeline.Change.WAIT, "rewind with increasing timestamps still needs confirmation");
        check(timeline.classify(latest, driveFrame(4, 105050, 102.05f, 2.05f, 5, 20, 0), true)
                == RaceTimeline.Change.REWIND, "detect a rewind animation with increasing timestamps");

        timeline.reset();
        check(timeline.classify(frame(5, 105.2f, .2f, 5), frame(4, 104.7f, 4.7f, 5), true)
                == RaceTimeline.Change.WAIT, "wait before annulling a completed lap");
        check(timeline.classify(frame(5, 105.2f, .2f, 5), frame(4, 104.75f, 4.75f, 5), true)
                == RaceTimeline.Change.REWIND, "confirm rewind over the line");
        timeline.reset();
        check(timeline.classify(latest, frame(0, .1f, .1f, 0), false) == RaceTimeline.Change.WAIT
                && timeline.classify(latest, frame(0, .2f, .2f, 0), true) == RaceTimeline.Change.RESTART,
                "a new race does not annul previous results");
    }

    private static void verifyPause() throws Exception {
        for (boolean resumedNearby : new boolean[]{true, false}) {
            LapLog.Recorder recorder = new LapLog.Recorder();
            for (int i = 0; i <= 12; i++) {
                if (i == 4 || i == 5) continue;
                float time = i * .5f;
                float position = i >= 6 && resumedNearby ? (i - 3) * 10 : i * 10;
                recorder.accept(driveFrame(4, 100000 + i * 500, 100 + time, time, 5, position, 0),
                        null, i == 6);
            }
            LapLog log = recorder.accept(frame(5, 106.05f, .05f, 6),
                    new LapTracker.Lap(5, 6000, 59, 30, 0));
            check(log != null && log.complete == resumedNearby, "only join a pause at the same road position");
            LapLog decoded = LapLog.decode(log.encode(), log.complete);
            check(decoded.hasGap(3, 4) != resumedNearby, "persist the pause join and genuine gap distinctly");
            check(decoded.length() == (resumedNearby ? 90 : 120), "no invented distance across the pause seam");
        }
    }

    private static void verifyRewind() {
        LapLog.Recorder recorder = new LapLog.Recorder();
        LapTracker tracker = new LapTracker();
        for (int i = 0; i <= 10; i++) {
            Telemetry sample = driveFrame(4, 100000 + i * 500, 100 + i * .5f, i * .5f, 8, i * 10, 255);
            recorder.accept(sample, tracker.accept(sample, 0));
        }
        Telemetry landing = driveFrame(4, 102000, 102, 2, 8, 40, 0);
        recorder.rewind(landing, null);
        tracker.rewind(landing);
        for (int i = 5; i <= 12; i++) {
            Telemetry sample = driveFrame(4, 100000 + i * 500, 100 + i * .5f, i * .5f, 8, i * 10, 0);
            recorder.accept(sample, tracker.accept(sample, 0));
        }
        Telemetry crossing = frame(5, 106.05f, .05f, 6);
        LapTracker.Lap firstFinish = tracker.accept(crossing, 0);
        LapLog saved = recorder.accept(crossing, firstFinish);
        check(saved != null && saved.complete && firstFinish.milliseconds == 6000, "same lap rewind stays complete");
        for (float[] sample : saved.values) {
            check(sample[LapLog.BRAKE] == (sample[LapLog.TIME] < 2 ? 100 : 0),
                    "remove old pedal data only from the rewound point onwards");
        }

        landing = driveFrame(4, 105000, 105, 5, 8, 100, 255);
        recorder.rewind(landing, saved);
        tracker.rewind(landing);
        Telemetry last = driveFrame(4, 105500, 105.5f, 5.5f, 8, 110, 255);
        recorder.accept(last, tracker.accept(last, 0));
        crossing = frame(5, 105.55f, .05f, 5.5f);
        LapTracker.Lap secondFinish = tracker.accept(crossing, 0);
        LapLog replacement = recorder.accept(crossing, secondFinish);
        check(replacement != null && replacement.complete && secondFinish.milliseconds == 5500,
                "rewinding across the finish preserves the saved prefix and produces a fresh result");
        check(replacement.values[0][LapLog.BRAKE] == 100 && replacement.values[6][LapLog.BRAKE] == 0
                && replacement.values[replacement.values.length - 1][LapLog.BRAKE] == 100,
                "the restored prefix and last two driving branches use the correct samples");
    }

    private static Telemetry driveFrame(int lap, int timestamp, float raceTime, float time, float lastLap,
            float position, int brake) {
        byte[] packet = dash(lap, raceTime, time, lastLap).putInt(4, timestamp)
                .putFloat(232, position).putFloat(280, position).put(304, (byte) brake).array();
        return Telemetry.decode(packet, packet.length);
    }

    private static LapLog recordLog(float duration, int first, float offset) {
        LapLog.Recorder recorder = new LapLog.Recorder();
        for (int i = first; i <= 10; i++) {
            float elapsed = duration * (i - 1) / 9;
            ByteBuffer sample = dash(4, 100 + elapsed, elapsed, 84);
            sample.putFloat(232, (i - 1) * 100f / 9 + offset).putFloat(236, 2.5f);
            sample.putFloat(280, (i - 1) * 100f / 9 + 2000);
            sample.put(304, (byte) 102);
            recorder.accept(Telemetry.decode(sample.array(), 331), null);
        }
        check(recorder.accept(frame(5, 106, .01f, 84), null) == null, "wait for delayed official lap time");
        LapLog log = recorder.accept(frame(5, 106.05f, .05f, duration),
                new LapTracker.Lap(5, Math.round(duration * 1000), 59, 30, 0));
        check(log != null, "flush previous lap, not the two packets from the next one");
        return log;
    }

    private static void verifyUdp(byte[] data) throws Exception {
        CountDownLatch bound = new CountDownLatch(1);
        CountDownLatch received = new CountDownLatch(2);
        AtomicReference<Throwable> failed = new AtomicReference<>();
        int port;
        try (DatagramSocket ephemeral = new DatagramSocket(0)) {
            port = ephemeral.getLocalPort();
        }
        try (Receiver receiver = new Receiver(port, new Receiver.Listener() {
            @Override public void onListening(Receiver source) { bound.countDown(); }
            @Override public void onPacket(Receiver source, Telemetry frame, int bytes) {
                if (bytes == 232 && frame == null || bytes == 331 && frame != null && frame.track == 59) {
                    received.countDown();
                }
            }
            @Override public void onError(Receiver source, String error) {
                failed.set(new IllegalStateException(error));
                bound.countDown();
            }
        }); DatagramSocket sender = new DatagramSocket()) {
            receiver.start();
            check(bound.await(3, TimeUnit.SECONDS), "receiver starts");
            if (failed.get() != null) throw new AssertionError(failed.get());
            InetAddress loopback = InetAddress.getByName("127.0.0.1");
            sender.send(new DatagramPacket(data, 232, loopback, port));
            sender.send(new DatagramPacket(data, data.length, loopback, port));
            check(received.await(3, TimeUnit.SECONDS), "UDP short then long packet");
        }
    }
}
