package io.pitwall.fmtelemetry;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Telemetry {
    static final int DASH_BYTES = 331;
    static final int LEGACY_DASH_BYTES = 311;
    static final float GRAVITY = 9.80665f;
    static final int UNKNOWN_TRACK = -1;

    final boolean racing;
    final int n4Line, shiftHint;
    final String model, circuit;
    static String label(ByteBuffer b, int offset, int max) {
        int size=0;
        while(size<max && b.get(offset+size)!=0) size++;
        return new String(b.array(),offset,size,java.nio.charset.StandardCharsets.US_ASCII).replaceAll("[^a-zA-Z0-9_. /-]","").trim();
    }
    final int timestamp, car, carClass, pi, track, lap, gear, throttle, brake, steering, place;
    final float rpm, maxRpm, lateral, longitudinal, speed, power, torque, fuel;
    final float currentLap, lastLap, bestLap, raceTime;
    final float positionX, positionY, positionZ, distance;
    final Wheel[] wheels = new Wheel[4];

    // Negative layout keys distinguish games without pretending they transmit a circuit ID.
    static final int HORIZON_BYTES = 324;
    static boolean horizon(int game) { return game == 5 || game == 6; }
    static String gameName(int track) { return "地平线 " + -track; }
    static String horizonCar(int track,int id) { return gameName(track) + " · 车辆 #" + (id > 0 ? id % 10000000 : "未知"); }
    private Telemetry(ByteBuffer data, boolean extended, int game) {
        int shift = horizon(game) ? 12 : 0;
        racing = data.getInt(0) == 1;
        n4Line = game==7||game==8 ? data.getInt(228) : 0;
        shiftHint = game==7||game==8 ? data.get(309) : 0;
        model = game==8 ? label(data,32,33) : "";
        circuit = game==8 ? label(data,132,48) : "";
        timestamp = data.getInt(4);
        maxRpm = number(data, 8);
        rpm = number(data, 16);
        // The G plot shows the load felt by the driver, opposite the car's acceleration.
        lateral = -number(data, 20) / GRAVITY;
        longitudinal = -number(data, 28) / GRAVITY;
        int raw = data.getInt(212);
        int grade = data.getInt(216), index = data.getInt(220);
        pi = index > 0 && index <= 999 ? index : -1;
        carClass = grade >= 0 && grade <= 8 && (grade != 0 || pi > 0) ? grade : -1;
        car = shift == 0 || raw <= 0 ? raw : raw < 10000000 ? game * 10000000 + raw : -1;
        positionX = number(data, 232 + shift);
        positionY = number(data, 236 + shift);
        positionZ = number(data, 240 + shift);
        speed = number(data, 244 + shift) * 3.6f;
        power = number(data, 248 + shift) / 1000;
        torque = number(data, 252 + shift);
        fuel = fraction(data, 276 + shift);
        distance = number(data, 280 + shift);
        bestLap = number(data, 284 + shift);
        lastLap = number(data, 288 + shift);
        currentLap = number(data, 292 + shift);
        raceTime = number(data, 296 + shift);
        lap = Short.toUnsignedInt(data.getShort(300 + shift));
        place = Byte.toUnsignedInt(data.get(302 + shift));
        throttle = Byte.toUnsignedInt(data.get(303 + shift));
        brake = Byte.toUnsignedInt(data.get(304 + shift));
        int code = Byte.toUnsignedInt(data.get(307 + shift));
        gear = code == 11 ? 255 : code;
        steering = data.get(308 + shift);
        track = extended ? data.getInt(327) : shift > 0 ? -game : UNKNOWN_TRACK;

        // Forza orders each four-wheel group FL, FR, RL, RR.
        for (int wheel = 0; wheel < wheels.length; wheel++) {
            int offset = wheel * Float.BYTES;
            float temp = number(data, 256 + shift + offset);
            float wear = extended ? fraction(data, 311 + offset) : Float.NaN;
            wheels[wheel] = new Wheel((temp - 32) * 5 / 9, wear,
                    number(data, 180 + offset), fraction(data, 68 + offset),
                    data.getInt(116 + offset) == 1);
        }
    }

    static Telemetry decode(byte[] bytes, int length) {
        return decode(bytes,length,0);
    }

    static Telemetry decode(byte[] bytes, int length, int game) {
        boolean valid = horizon(game) ? length == HORIZON_BYTES : length == DASH_BYTES || length == LEGACY_DASH_BYTES;
        if (bytes == null || !valid || bytes.length < length) {
            return null;
        }
        ByteBuffer data = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN);
        boolean tagged = length==331 && data.get(224)==80 && data.get(225)==78 && data.get(226)==52;
        if (tagged != (game==7 || game==8)) return null;
        if (tagged && (data.get(227)!=game || data.getInt(212)/10000000!=game ||
                (game==7?data.getInt(327)!=-7:data.getInt(327)/10000000!=-8) ||
                data.getInt(228)<0 || data.getInt(228)>30000 || data.get(309)<0 || data.get(309)>2)) return null;
        int flag = data.getInt(0);
        return flag == 0 || flag == 1 ? new Telemetry(data, length == DASH_BYTES, game) : null;
    }

    // Dash Steer is signed S8. The two endpoints have different magnitudes.
    float steeringInput() {
        if(track==-7)return Float.NaN;
        return steering / (steering < 0 ? 128f : 127f);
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

    private static float fraction(ByteBuffer data, int offset) {
        float n=number(data,offset);
        return n>=0 && n<=1?n:Float.NaN;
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
