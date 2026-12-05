package io.pitwall.fmtelemetry;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Telemetry {
    static final int DASH_BYTES = 331;
    static final int LEGACY_DASH_BYTES = 311;
    static final float GRAVITY = 9.80665f;
    static final int UNKNOWN_TRACK = -1;

    final boolean racing;
    final int timestamp, car, track, lap, gear, throttle, brake, steering, place;
    final float rpm, maxRpm, lateral, longitudinal, speed, power, torque, fuel;
    final float currentLap, lastLap, bestLap, raceTime;
    final float positionX, positionY, positionZ, distance;
    final Wheel[] wheels = new Wheel[4];

    private Telemetry(ByteBuffer data, boolean extended) {
        racing = data.getInt(0) == 1;
        timestamp = data.getInt(4);
        maxRpm = number(data, 8);
        rpm = number(data, 16);
        // The G plot shows the load felt by the driver, opposite the car's acceleration.
        lateral = -number(data, 20) / GRAVITY;
        longitudinal = -number(data, 28) / GRAVITY;
        car = data.getInt(212);
        positionX = number(data, 232);
        positionY = number(data, 236);
        positionZ = number(data, 240);
        speed = number(data, 244) * 3.6f;
        power = number(data, 248) / 1000;
        torque = number(data, 252);
        fuel = number(data, 276);
        distance = number(data, 280);
        bestLap = number(data, 284);
        lastLap = number(data, 288);
        currentLap = number(data, 292);
        raceTime = number(data, 296);
        lap = Short.toUnsignedInt(data.getShort(300));
        place = Byte.toUnsignedInt(data.get(302));
        throttle = Byte.toUnsignedInt(data.get(303));
        brake = Byte.toUnsignedInt(data.get(304));
        gear = Byte.toUnsignedInt(data.get(307));
        steering = data.get(308);
        track = extended ? data.getInt(327) : UNKNOWN_TRACK;

        // Forza orders each four-wheel group FL, FR, RL, RR.
        for (int wheel = 0; wheel < wheels.length; wheel++) {
            int offset = wheel * Float.BYTES;
            float temp = number(data, 256 + offset);
            float wear = extended ? number(data, 311 + offset) : Float.NaN;
            wheels[wheel] = new Wheel((temp - 32) * 5 / 9, wear,
                    number(data, 180 + offset), number(data, 68 + offset),
                    data.getInt(116 + offset) == 1);
        }
    }

    static Telemetry decode(byte[] bytes, int length) {
        if ((length != DASH_BYTES && length != LEGACY_DASH_BYTES) || bytes.length < length) {
            return null;
        }
        ByteBuffer data = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN);
        int flag = data.getInt(0);
        return flag == 0 || flag == 1 ? new Telemetry(data, length == DASH_BYTES) : null;
    }

    float totalG() {
        return (float) Math.hypot(lateral, longitudinal);
    }

    boolean hasTireSlip() {
        for (Wheel wheel : wheels) {
            if (wheel.isSlipping()) return true;
        }
        return false;
    }

    private static float number(ByteBuffer data, int offset) {
        float value = data.getFloat(offset);
        return Float.isFinite(value) ? value : Float.NaN;
    }

    static final class Wheel {
        final float temperature, wear, slip, suspension;
        final boolean onKerb;

        Wheel(float temperature, float wear, float slip, float suspension, boolean onKerb) {
            this.temperature = temperature;
            this.wear = wear;
            this.slip = slip;
            this.suspension = suspension;
            this.onKerb = onKerb;
        }

        boolean isSlipping() {
            return Math.abs(slip) > 1f;
        }

        float treadRemaining() {
            return 1f - wear;
        }
    }
}
