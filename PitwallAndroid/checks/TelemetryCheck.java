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
import java.util.EnumSet;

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
        data.putInt(212, 30).putInt(216, 5).putInt(220, 795).putFloat(244, 50).putFloat(248, 203000).putFloat(276, .62f);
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
        check(frame.carClass == 5 && frame.pi == 795 && Telemetry.decode(data,311).pi == 795, "class and PI");
        check(frame.speed == 180 && frame.power == 203 && frame.rpm == 6125, "speed/power/RPM");
        check(frame.lateral == 1 && frame.longitudinal == -2, "driver-load G units and signs");
        check(Math.abs(frame.totalG() - Math.sqrt(5)) < 0.00001, "planar total G");
        for(int len:new int[]{311,331})for(int raw:new int[]{-128,-64,0,64,127}){
            byte[] steer=dash(1,100,10,90).put(308,(byte)raw).array();
            Telemetry t=Telemetry.decode(java.util.Arrays.copyOf(steer,len),len);
            check(t.steering==raw && Math.abs(t.steeringInput()-raw/(raw<0?128f:127f))<.000001f,"Dash signed steering "+raw);
        }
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
        for(int title:new int[]{5,6}){
            byte[] fh=new byte[324];
            System.arraycopy(data,0,fh,0,232);System.arraycopy(data,232,fh,244,79);
            fh[319]=11;
            Telemetry h=Telemetry.decode(fh,324,title);
            check(h!=null && h.carClass==5 && h.pi==795 && h.track==-title && h.car==title*10000000+30 && h.gear==255 && h.steering==-128,"FH identity, neutral, steering");
            check(h.speed==frame.speed && h.currentLap==frame.currentLap && h.wheels[0].temperature==frame.wheels[0].temperature
                && Float.isNaN(h.wheels[0].wear) && h.throttle==255 && Telemetry.decode(data,331,title)==null,"FH dash offsets");
        }
        byte[] shift=data.clone();shift[307]=11;check(Telemetry.decode(shift,331).gear==255,"shift neutral");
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
        verifyCareerFinish();
        verifySeparateFinishFields();
        verifyCurveViewport();
        verifyTrackLayout();
        verifyTrackLayoutPack();
        verifyMapAlignment();
        verifyStartAlignment();
        verifyPlayback();
        if (args.length > 0) {
            Path assets = Paths.get(args[0]);
            verifyTrackMaps(assets);
            verifyRealWidths(assets.resolveSibling("real-track-widths"));
        }
        verifyUdp(data);
        verifyRebind(true);
        verifyRebind(false);
        System.out.println("Telemetry checks passed: Dash, kerb flags, laps, pause and rewind, chart zoom, track alignment, replay, and UDP.");
    }

    private static void verifyRealWidths(Path directory) throws Exception {
        for (int track : new int[]{16, 40, 100, 232, 840, 990}) {
            TrackMap map = TrackMap.readRealWidths(Files.newInputStream(directory.resolve(track + ".csv")));
            float[] guide = map.guide();
            float min = Float.POSITIVE_INFINITY, max = 0;
            for (int i = 0; i < guide.length; i += 20) {
                TrackMap.Section section = map.nearestSection(guide[i], guide[i + 1]);
                check(section != null && section.width() >= 2 && section.width() <= 45,
                        "valid Atlas width profile for layout " + track);
                min = Math.min(min, section.width());
                max = Math.max(max, section.width());
            }
            check(map.realReference() && map.contours.length == 2 && max - min > 2,
                    "Atlas road edges and varying widths for layout " + track);
        }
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
        float duration = count * .2f;
        LapLog clipped = new LapLog(Arrays.copyOfRange(log, 4, count - 3), false);
        float[] clippedStart = clipped.alignmentStart(duration);
        check(clipped.startPosition(duration) == null && clippedStart != null
                && StartMapAlignment.fit(map, clipped, clippedStart) != null,
                "align a complete route when a few samples around the timing line were missed");
        float[][] shortGap = log.clone(), missingCorner = log.clone();
        for (int i = 90; i < log.length; i++) {
            shortGap[i] = log[i].clone();
            shortGap[i][LapLog.TIME] += .9f;
            missingCorner[i] = log[i].clone();
            missingCorner[i][LapLog.TIME] += 3;
        }
        LapLog acrossGap = new LapLog(shortGap, false);
        check(StartMapAlignment.fit(map, acrossGap, acrossGap.alignmentStart(duration + .9f)) != null,
                "a small gap in an otherwise complete lap can still supply a usable reference");
        check(new LapLog(missingCorner, false).alignmentStart(duration + 3) == null
                && new LapLog(Arrays.copyOfRange(log, 25, log.length), false).alignmentStart(duration) == null,
                "do not align on a large telemetry gap or a late join");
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
        legacy.reset();
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(legacy))) {
            output.writeInt(2);
            output.writeInt(slower.values.length);
            for (float[] sample : slower.values) {
                for (int field = 0; field < 27; field++) output.writeFloat(sample[field]);
            }
        }
        check(LapLog.decode(legacy.toByteArray(), true).length() == slower.length(),
                "open v2 logs with pause markers");
        byte[] packed = slower.encode();
        try {
            LapLog.decode(Arrays.copyOf(packed, packed.length - 2), true);
            throw new AssertionError("a truncated gzip trailer cannot be accepted");
        } catch (IOException expected) {
            // Corrupt cache is detected without deleting the lap time.
        }
        LapLog.Recorder missing = new LapLog.Recorder();
        missing.accept(frame(1, 100, 0, 22), null);
        missing.accept(driveFrame(1, 100500, 100.5f, .5f, 22, Float.NaN, 0), null);
        missing.accept(frame(1, 101, 1, 22), null);
        LapLog noPosition = missing.completed(new LapTracker.Lap(2, 1000, 59, 30, 0));
        check(noPosition != null && !noPosition.complete && noPosition.values.length == 3,
                "mark missing track coordinates as partial and retain the other data");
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

    private static void verifyCareerFinish() {
        verifyFinalWithoutNextLap();
        for (int endCounter : new int[]{4, 5}) {
            LapTracker tracker = new LapTracker();
            LapLog.Recorder recorder = new LapLog.Recorder();
            for (int i = 0; i < 40; i++) {
                Telemetry sample = frame(4, 100 + i * .5f, i * .5f, 21);
                check(tracker.accept(sample, 0) == null, "no completed lap when still driving");
                recorder.accept(sample, null);
            }
            check(tracker.finishPacket(finishFrame(false, 4, 119.5f, 19.5f, 21, 0), 0) == null
                    && tracker.finishWithoutResult(0) == null, "stopping or pausing does not finish an incomplete lap");
            Telemetry result = finishFrame(false, endCounter, 120, 0, 20, 0);
            LapTracker.Lap saved = tracker.finishPacket(result, 0);
            check(saved != null && saved.number == 5 && saved.milliseconds == 20000 && !saved.estimated,
                    "save the official result in a stopped packet with or without the counter change");
            LapLog log = recorder.completed(saved);
            check(log != null && log.complete && log.values.length == 40, "save the last lap's active driving samples");
            check(tracker.finishPacket(result, 0) == null && tracker.finishWithoutResult(0) == null
                    && tracker.accept(frame(5, 120.1f, .1f, 20), 0) == null, "no duplicate after a finish result");
        }

        LapTracker tracker = new LapTracker();
        tracker.accept(frame(4, 119.95f, 19.95f, 21), 0);
        check(tracker.accept(frame(5, 120.03f, .03f, 21), 0) == null, "wait for the final lap's official time");
        LapTracker.Lap saved = tracker.finishWithoutResult(0);
        check(saved != null && saved.estimated && saved.milliseconds == 20000
                && tracker.finishWithoutResult(0) == null, "estimate only a confirmed counter change without LastLap");

        tracker.reset();
        tracker.accept(frame(4, 119.95f, 19.95f, 21), 0);
        check(tracker.observeFinishReset(frame(4, 120, 0, 20))
                && tracker.observeFinishReset(frame(4, 120.02f, .02f, 20)),
                "repeated early results do not become a rewind");
        saved = tracker.finishWithoutResult(0);
        check(saved != null && !saved.estimated && saved.number == 5 && saved.milliseconds == 20000,
                "a final racing packet can reset the timer before it updates the counter");
        check(tracker.observeFinishReset(frame(4, 120.03f, .03f, 20))
                && tracker.finishWithoutResult(0) == null, "late repeats cannot undo or duplicate a saved result");

        tracker.reset();
        tracker.accept(frame(4, 119.95f, 19.95f, 21), 0);
        check(tracker.observeFinishReset(frame(4, 120, 0, 20)), "capture an early official finish");
        saved = tracker.accept(frame(5, 120.05f, .05f, 21), 0);
        check(saved != null && saved.number == 5 && !saved.estimated && saved.milliseconds == 20000,
                "keep the early result when the next packet advances the counter with stale LastLap");

        for (boolean counterFirst : new boolean[]{false, true}) {
            tracker.reset();
            LapLog.Recorder recorder = new LapLog.Recorder();
            for (int i = 0; i < 400; i++) {
                Telemetry sample = frame(4, 100 + i * .05f, i * .05f, 21);
                recorder.accept(sample, tracker.accept(sample, 0));
            }
            if (counterFirst) {
                Telemetry next = frame(5, 120.01f, .01f, 21);
                recorder.accept(next, tracker.accept(next, 0));
            }
            byte[] result = dash(0, 0, 0, 20).putInt(0, 0).putInt(212, 0).putInt(327, 0).array();
            saved = tracker.finishPacket(Telemetry.decode(result, result.length), 0);
            check(saved != null && saved.number == 5 && !saved.estimated && saved.milliseconds == 20000
                    && saved.carClass == 5 && saved.pi == 795 && saved.car == 30 && saved.track == 59, "recover official result with reset clocks, counter and IDs");
            LapLog log = recorder.completed(saved);
            check(log != null && log.complete && log.values.length >= 390, "keep the final lap's driving log");
        }

        tracker.reset();
        tracker.accept(frame(4, 119.97f, 19.97f, 21), 0);
        byte[] stale = dash(0, 0, 0, 21).putInt(0, 0).putInt(212, 0).putInt(327, 0).array();
        byte[] otherCar = dash(0, 0, 0, 20).putInt(0, 0).putInt(212, 31).array();
        check(tracker.finishPacket(Telemetry.decode(stale, stale.length), 0) == null
                && tracker.finishPacket(Telemetry.decode(otherCar, otherCar.length), 0) == null
                && tracker.finishWithoutResult(0) == null, "cleared pause packets and unrelated results do not create laps");
        check(tracker.finishPacket(finishFrame(false, 5, 0, 0, 0, 0), 0) == null,
                "a stopped counter change with cleared clocks waits for the result");
        saved = tracker.finishWithoutResult(0);
        check(saved != null && saved.number == 5 && saved.estimated && saved.milliseconds == 19970,
                "preserve final driving time when only the incremented counter survives");

        tracker.reset();
        tracker.accept(frame(4, 119.97f, 19.97f, 21), 0);
        check(tracker.accept(frame(5, 120.01f, .01f, 21), 0) == null, "hold the last lap during the flag");
        saved = tracker.finishPacket(finishFrame(false, 5, 123, 3, 20, 0), 0);
        check(saved != null && saved.number == 5 && !saved.estimated && saved.milliseconds == 20000,
                "save an exact result after the game's finish animation");

        tracker.reset();
        tracker.accept(frame(4, 119.97f, 19.97f, 21), 0);
        check(tracker.accept(frame(5, 120.01f, 20.01f, 21), 0) == null,
                "a counter change can arrive while the old lap timer is still running");
        saved = tracker.finishWithoutResult(0);
        check(saved != null && saved.number == 5 && saved.estimated && saved.milliseconds == 19970,
                "keep an estimated result if the game never resets the lap timer");

        RaceTimeline timeline = new RaceTimeline();
        Telemetry lastDriving = frame(4, 119.97f, 19.97f, 21);
        Telemetry equalTimestamp = frame(5, 119.97f, 0, 21);
        Telemetry equalTimestampResult = frame(5, 119.97f, 0, 19.97f);
        check(timeline.classify(lastDriving, lastDriving, true) == RaceTimeline.Change.WAIT
                && timeline.classify(lastDriving, equalTimestamp, true) == RaceTimeline.Change.FORWARD
                && timeline.classify(equalTimestamp, equalTimestampResult, true) == RaceTimeline.Change.FORWARD,
                "process finish fields that update on a repeated timestamp");

        tracker.reset();
        tracker.accept(finishFrame(true, 4, 119.96f, 19.96f, 21, -2), 0);
        check(tracker.accept(finishFrame(true, 5, 120.04f, .04f, 20, 2), 0) != null,
                "learn the timing line from a normal lap");
        tracker.accept(finishFrame(true, 5, 139.76f, 19.76f, 20, -12), 0);
        check(tracker.finishWithoutResult(0) == null, "do not estimate a lap stopping before the timing line");
        tracker.accept(finishFrame(true, 5, 140.24f, 20.24f, 20, 12), 0);
        saved = tracker.finishWithoutResult(0);
        check(saved != null && saved.number == 6 && saved.estimated && saved.milliseconds == 20000,
                "estimate a lap crossing the learned timing line when the game stops reporting results");
    }

    private static void verifyFinalWithoutNextLap() {
        LapTracker t = new LapTracker();
        t.accept(frame(4,119.95f,19.95f,21),0);
        Telemetry empty = frame(0,0,0,0);
        check(t.settling(empty) && t.finishPacket(empty,0)==null, "retained car, blank results do not manufacture a time");
        Telemetry result = frame(0,0,0,20);
        LapTracker.Lap saved = t.finishPacket(result,0);
        check(saved!=null && !saved.estimated && saved.number==5 && saved.milliseconds==20000
                && t.finishPacket(result,1)==null, "racing flag retained, blank clocks then official final");
        t.reset();
        t.accept(frame(4,119.95f,19.95f,21),0);
        t.accept(frame(4,120,20,20),0);
        check(t.officialReady() && t.finishWithoutResult(0).number==5 && !t.officialReady(), "result without counter or silence");
        check(t.accept(frame(5,120.1f,.1f,20),1)==null, "no duplicate when counter arrives");
        t.reset();
        t.accept(frame(4,119.95f,19.95f,21),0);
        Telemetry bestOnly=Telemetry.decode(dash(4,120,0,21).putFloat(284,20).array(),331);
        check(t.observeFinishReset(bestOnly) && t.officialReady() && !t.finishWithoutResult(0).estimated, "new best with matching clock");
        t.reset();
        t.accept(frame(4,119.95f,19.95f,21),0);
        Telemetry changed=Telemetry.decode(dash(5,120,0,20).putInt(220,867).putInt(216,6).array(),331);
        check(t.accept(changed,0).pi==795,"use the timed lap's PI, not next lap's");
        t.reset();
        t.accept(finishFrame(true,4,119.96f,19.96f,21,-2),0);
        t.accept(finishFrame(true,5,120.04f,.04f,20,2),0);
        t.accept(finishFrame(true,5,139.76f,19.76f,20,-12),0);
        t.accept(finishFrame(true,5,140.24f,20.24f,20,12),0);
        t.accept(finishFrame(true,5,143,23,20,150),0);
        check(t.awaitingResult() && t.finishWithoutResult(0).milliseconds==20000,"post-race coast preserves crossing");
    }

    private static void verifySeparateFinishFields() {
        LapTracker tracker = new LapTracker();
        LapLog.Recorder recorder = new LapLog.Recorder();
        for (int i = 0; i < 400; i++) {
            Telemetry packet = frame(4, 100 + i * .05f, i * .05f, 21);
            recorder.accept(packet, tracker.accept(packet, 0));
        }
        check(tracker.observeFinishReset(frame(4, 120, 0, 21))
                && tracker.observeFinishReset(frame(4, 120.05f, .05f, 21))
                && tracker.observeFinishReset(frame(4, 120.45f, .45f, 0)),
                "do not erase the log when CurrentLap resets several packets before LastLap");
        check(tracker.finishWithoutResult(0) == null, "a reset alone does not prove a finish");
        Telemetry result = Telemetry.decode(dash(0, 0, 0, 20).putInt(212, 0).putInt(327, 0).array(), 331);
        check(LapTracker.resultPacket(result), "a flagged packet with cleared session fields is a result candidate");
        LapTracker.Lap finalLap = tracker.finishPacket(result, 0);
        check(finalLap != null && finalLap.milliseconds == 20000 && finalLap.number == 5
                && !finalLap.estimated && tracker.finishPacket(result, 1) == null,
                "accept an official result before IsRaceOn clears only once");
        LapLog log = recorder.completed(finalLap);
        check(log != null && log.complete && log.values.length >= 390,
                "keep all active driving samples when CurrentLap was cleared");

        tracker.reset();
        tracker.accept(frame(4, 119.8f, 19.8f, 20), 0);
        tracker.accept(frame(4, 119.85f, 19.85f, 0), 0);
        tracker.accept(frame(4, 119.9f, 19.9f, 20), 0);
        check(tracker.finishWithoutResult(0) == null,
                "restoring a temporarily blank LastLap is not evidence of a finish");
        check(!tracker.observeFinishReset(frame(4, 100.1f, .1f, 20)),
                "a race clock rollback near lap start can still indicate a rewind");

        for (boolean officialFirst : new boolean[]{false, true}) {
            tracker.reset();
            recorder.reset();
            for (int i = 0; i <= 40; i++) {
                Telemetry sample = frame(4, 100 + i * .5f, i * .5f, 21);
                recorder.accept(sample, tracker.accept(sample, 0));
            }
            Telemetry counter = frame(5, 120.01f, 20.01f, officialFirst ? 20 : 21);
            LapTracker.Lap lap = tracker.accept(counter, 0);
            LapLog first = recorder.accept(counter, lap);
            Telemetry reset = frame(5, 120.05f, .05f, 20);
            check(tracker.delayedTimerReset(reset) && !tracker.observeFinishReset(reset),
                    "a delayed timer reset is forward progress on the new lap");
            LapTracker.Lap delayed = tracker.accept(reset, 0);
            LapLog next = recorder.accept(reset, delayed);
            check(officialFirst ? lap != null && first.complete && delayed == null
                    : lap == null && delayed != null && next.complete,
                    "counter-first settlement saves the previous log once");
            for (int i = 1; i <= 38; i++) {
                Telemetry sample = frame(5, 120 + i * .5f, i * .5f, 20);
                recorder.accept(sample, tracker.accept(sample, 0));
            }
            Telemetry crossing = frame(6, 139.05f, .05f, 19);
            LapLog second = recorder.accept(crossing, tracker.accept(crossing, 0));
            check(second != null && second.complete && second.values[0][LapLog.TIME] == .05f,
                    "stale clock samples must not erase the next lap");
        }
        System.out.println("Finish checks passed: delayed timer, early timer, cleared IDs, stale results and logs.");
    }

    private static Telemetry finishFrame(boolean racing, int lap, float raceTime, float time,
            float lastLap, float position) {
        byte[] packet = dash(lap, raceTime, time, lastLap).putInt(0, racing ? 1 : 0)
                .putFloat(232, position).array();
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

    private static void verifyRebind(boolean release) throws Exception {
        CountDownLatch result = new CountDownLatch(1);
        AtomicReference<Boolean> ok = new AtomicReference<>();
        try (DatagramSocket busy = new DatagramSocket(0);
             Receiver receiver = new Receiver(busy.getLocalPort(), new Receiver.Listener() {
                 public void onListening(Receiver source) { ok.set(true); result.countDown(); }
                 public void onPacket(Receiver source, Telemetry frame, int bytes) {}
                 public void onError(Receiver source, String error) { ok.set(false); result.countDown(); }
             },6)) {
            receiver.start();
            if (release) { Thread.sleep(130); busy.close(); }
            check(result.await(3,TimeUnit.SECONDS) && ok.get()==release, "exclusive UDP retry, release=" + release);
        }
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
