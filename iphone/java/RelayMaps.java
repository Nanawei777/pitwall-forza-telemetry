package io.pitwall.fmtelemetry;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class RelayMaps {
    private final Map<Integer, TrackLayout> calibrations;
    private final Map<Integer, Optional<TrackMap>> maps = new ConcurrentHashMap<>();

    RelayMaps() throws IOException {
        try (var input = IphoneRelay.resource("/assets/pitwall-track-layouts.pitmaps")) {
            calibrations = input == null ? Map.of() : TrackLayoutPack.read(input);
        }
    }

    Map<String, ?> describe(int track, LapLog lap, long milliseconds) {
        var calibration = calibrations.get(track);
        if (calibration != null) return measured(calibration);
        TrackMap map = maps.computeIfAbsent(track, key -> Optional.ofNullable(load(key))).orElse(null);
        if (map == null) return Map.of();
        String source = map.realReference() ? "现实道路宽度参考"
                : map.measured() ? "游戏内赛道路面"
                : map.worldCoordinates ? "游戏内中心路线" : "路线示意";
        if (!map.worldCoordinates && lap != null) {
            float[] start = lap.startPosition(milliseconds / 1000f);
            var alignment = StartMapAlignment.fit(map, lap, start);
            if (alignment == null) {
                return response(map, source);
            }
            map = map.align(alignment);
        }
        return response(map, source);
    }

    private static Map<String, ?> response(TrackMap map, String source) {
        float[] guide = map.guide();
        float[][] contours = map.measured() || guide == null ? map.contours : new float[0][];
        return Map.of("source", source, "aligned", map.worldCoordinates,
                "world", map.worldCoordinates || map.realReference(), "aspect", map.aspect,
                "contours", contours, "guide", guide == null ? new float[0] : guide);
    }

    private static TrackMap load(int id) {
        TrackMap map = null;
        try (var input = IphoneRelay.resource("/assets/track-maps/" + id + ".bin")) {
            if (input != null) map = TrackMap.read(input);
        } catch (IOException error) {
            System.err.println("Track map " + id + ": " + error.getMessage());
        }
        if (map != null && map.worldCoordinates) return map;
        try (var input = IphoneRelay.resource("/assets/real-track-widths/" + id + ".csv")) {
            if (input != null) return TrackMap.readRealWidths(input);
        } catch (IOException error) {
            System.err.println("Track reference " + id + ": " + error.getMessage());
        }
        return map;
    }

    private static Map<String, ?> measured(TrackLayout layout) {
        List<float[]> road = new ArrayList<>(layout.sections.length);
        TrackLayout.Section previous = null;
        for (var section : layout.sections) {
            if (previous != null && !previous.connects(section)) road.add(null);
            if (section != null) {
                road.add(new float[]{section.left.x, section.left.z, section.right.x, section.right.z});
            }
            previous = section;
        }
        if (layout.closed && previous != null && previous.connects(layout.sections[0])) road.add(road.get(0));
        return Map.of("source", "你的游戏双边标定", "aligned", true, "world", true, "road", road);
    }
}
