package io.pitwall.fmtelemetry;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

final class TrackLayoutPack {
    static final String FILE_NAME = "pitwall-track-layouts.pitmaps";
    private static final int MAGIC = 0x50574d50; // PWMP
    private static final int VERSION = 1;
    private static final int MAX_TRACKS = 512;
    private static final int MAX_LAYOUT_BYTES = 256 * 1024;
    private static final int MAX_PACK_BYTES = 32 * 1024 * 1024;

    private TrackLayoutPack() { }

    static void write(OutputStream stream, Map<Integer, byte[]> saved) throws IOException {
        validateCount(saved.size());
        int remaining = MAX_PACK_BYTES;
        for (Map.Entry<Integer, byte[]> entry : saved.entrySet()) {
            byte[] encoded = entry.getValue();
            validateEntry(entry.getKey(), encoded.length, remaining);
            decodeLayout(encoded);
            remaining -= encoded.length;
        }

        DataOutputStream output = new DataOutputStream(new BufferedOutputStream(stream));
        output.writeInt(MAGIC);
        output.writeInt(VERSION);
        output.writeInt(saved.size());
        for (Map.Entry<Integer, byte[]> entry : saved.entrySet()) {
            output.writeInt(entry.getKey());
            output.writeInt(entry.getValue().length);
            output.write(entry.getValue());
        }
        output.flush();
    }

    static Map<Integer, TrackLayout> read(InputStream stream) throws IOException {
        DataInputStream input = new DataInputStream(new BufferedInputStream(stream));
        if (input.readInt() != MAGIC || input.readInt() != VERSION) throw new IOException("Unknown track pack format");
        int count = input.readInt();
        validateCount(count);
        Map<Integer, TrackLayout> layouts = new LinkedHashMap<>();
        int remaining = MAX_PACK_BYTES;
        for (int i = 0; i < count; i++) {
            int track = input.readInt();
            int length = input.readInt();
            validateEntry(track, length, remaining);
            if (layouts.containsKey(track)) throw new IOException("Duplicate track layout " + track);
            byte[] encoded = new byte[length];
            input.readFully(encoded);
            layouts.put(track, decodeLayout(encoded));
            remaining -= length;
        }
        if (input.read() != -1) throw new IOException("Unexpected data after track layouts");
        return Collections.unmodifiableMap(layouts);
    }

    private static void validateCount(int count) throws IOException {
        if (count < 1 || count > MAX_TRACKS) throw new IOException("Invalid number of calibrated layouts");
    }

    private static void validateEntry(int track, int length, int remaining) throws IOException {
        if (track < 0 || length < 1 || length > MAX_LAYOUT_BYTES || length > remaining) {
            throw new IOException("Invalid track pack entry");
        }
    }

    private static TrackLayout decodeLayout(byte[] encoded) throws IOException {
        TrackLayout layout = TrackLayout.decode(encoded);
        TrackLayout.Section[] sections = layout.sections;
        for (int i = layout.closed ? 0 : 1; i < sections.length; i++) {
            TrackLayout.Section previous = sections[i == 0 ? sections.length - 1 : i - 1];
            if (previous != null && previous.connects(sections[i]) && previous.width > 0 && sections[i].width > 0) {
                return layout;
            }
        }
        throw new IOException("Track layout contains no joined boundaries");
    }
}
