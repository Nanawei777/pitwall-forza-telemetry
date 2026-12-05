package io.pitwall.fmtelemetry;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Demo {
    static final int TRACK = 38;
    static final int CAR = 2352;
    private static final float[] LAP_TIMES = {76.829f, 75.467f, 74.918f};

    static Telemetry frame(long milliseconds) {
        float elapsed = milliseconds / 1000f;
        float raceTime = LAP_TIMES[0] + LAP_TIMES[1] + 13.4f + elapsed;
        float current = 13.4f + elapsed;
        int lap = 2;
        while (current >= LAP_TIMES[lap % LAP_TIMES.length]) {
            current -= LAP_TIMES[lap % LAP_TIMES.length];
            lap++;
        }

        float acceleration = (float) Math.cos(elapsed * .48);
        float corner = (float) Math.sin(elapsed * .92 + .7);
        float speed = 44 + 13 * (float) Math.sin(elapsed * .48);
        ByteBuffer data = ByteBuffer.allocate(Telemetry.DASH_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0, 1).putInt(4, (int) milliseconds);
        data.putFloat(8, 8400).putFloat(16, 5720 + 1420 * acceleration);
        data.putFloat(20, corner * 13).putFloat(28, acceleration * 11);
        data.putInt(212, CAR).putInt(327, TRACK);
        data.putFloat(244, speed).putFloat(248, 176000 + 79000 * acceleration);
        data.putFloat(252, 343 + 83 * acceleration).putFloat(276, Math.max(.1f, .68f - elapsed / 800));
        data.putFloat(284, lap == 2 ? LAP_TIMES[1] : LAP_TIMES[2]);
        data.putFloat(288, LAP_TIMES[(lap - 1) % LAP_TIMES.length]);
        data.putFloat(292, current).putFloat(296, raceTime);
        data.putShort(300, (short) lap).put(302, (byte) 3);
        data.put(303, (byte) (48 + Math.max(0, acceleration) * 207));
        data.put(304, (byte) (Math.max(0, -acceleration) * 210));
        data.put(307, (byte) (speed > 49 ? 5 : speed > 39 ? 4 : 3));
        data.put(308, (byte) (corner * 91));

        float[] baseTemp = {94, 82, 70, 107};
        for (int wheel = 0; wheel < 4; wheel++) {
            int offset = wheel * Float.BYTES;
            float load = (wheel % 2 == 0 ? corner : -corner);
            data.putFloat(256 + offset, (baseTemp[wheel] + 5 * load) * 9 / 5 + 32);
            data.putFloat(311 + offset, .09f + .03f * wheel);
            data.putFloat(68 + offset, .5f + .3f * load);
            data.putFloat(180 + offset, .59f + .48f * load);
            data.putInt(116 + offset, wheel == 0 && corner < -.9f ? 1 : 0);
        }
        return Telemetry.decode(data.array(), data.capacity());
    }
}
