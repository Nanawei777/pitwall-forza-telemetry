package io.pitwall.fmtelemetry;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class RelayLaps {
    private static final int FORMAT = 0x50574931;
    private final Path directory;
    private final NavigableMap<Long, LapTracker.Lap> rows = new TreeMap<>();

    RelayLaps(Path directory) throws IOException {
        this.directory = Files.createDirectories(directory);
        try (var files = Files.newDirectoryStream(directory, "*.lap")) {
            for (Path file : files) {
                try (var input = input(file)) {
                    LapTracker.Lap lap = readHeader(input);
                    if (!file.equals(path(lap.id))) throw new IOException("Lap ID mismatch");
                    rows.put(lap.id, lap);
                } catch (IOException error) {
                    System.err.println(file.getFileName() + ": " + error.getMessage());
                }
            }
        }
    }

    synchronized List<LapTracker.Lap> list() {
        return new ArrayList<>(rows.descendingMap().values());
    }

    synchronized LapTracker.Lap find(long id) { return rows.get(id); }

    synchronized LapTracker.Lap save(LapTracker.Lap source, LapLog log) throws IOException {
        long id = Math.max(System.currentTimeMillis(), rows.isEmpty() ? 1 : rows.lastKey() + 1);
        byte[] data = log == null ? new byte[0] : log.encode();
        LapTracker.Lap lap = new LapTracker.Lap(source.number, source.milliseconds, source.track, source.car,
                source.recordedAt, id, log == null ? 0 : log.values.length, log != null && log.complete);
        Path temporary = Files.createTempFile(directory, "lap-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                out.writeInt(FORMAT);
                out.writeInt(lap.number);
                out.writeLong(lap.milliseconds);
                out.writeInt(lap.track);
                out.writeInt(lap.car);
                out.writeLong(lap.recordedAt);
                out.writeLong(lap.id);
                out.writeInt(lap.sampleCount);
                out.writeBoolean(lap.completeLog);
                out.write(data);
            }
            Files.move(temporary, path(id), StandardCopyOption.ATOMIC_MOVE);
            rows.put(id, lap);
            return lap;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    synchronized LapLog log(LapTracker.Lap lap) throws IOException {
        if (lap == null || lap.sampleCount == 0 || !rows.containsKey(lap.id)) return null;
        try (var input = input(path(lap.id))) {
            readHeader(input);
            return LapLog.decode(input.readAllBytes(), lap.completeLog);
        }
    }

    synchronized void remove(Collection<Long> ids) throws IOException {
        for (long id : ids) {
            if (!rows.containsKey(id)) continue;
            Files.deleteIfExists(path(id));
            rows.remove(id);
        }
    }

    synchronized void keepBest() throws IOException {
        Map<String, LapTracker.Lap> best = new HashMap<>();
        for (var lap : list()) {
            best.merge(lap.track + "/" + lap.car, lap, (a, b) -> a.milliseconds <= b.milliseconds ? a : b);
        }
        Set<Long> retained = new HashSet<>();
        for (var lap : best.values()) retained.add(lap.id);
        remove(rows.keySet().stream().filter(id -> !retained.contains(id)).toList());
    }

    private Path path(long id) { return directory.resolve(id + ".lap"); }

    private static LapTracker.Lap readHeader(DataInputStream in) throws IOException {
        if (in.readInt() != FORMAT) throw new IOException("Unknown lap format");
        return new LapTracker.Lap(in.readInt(), in.readLong(), in.readInt(), in.readInt(),
                in.readLong(), in.readLong(), in.readInt(), in.readBoolean());
    }

    private static DataInputStream input(Path file) throws IOException {
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(file)));
    }
}
