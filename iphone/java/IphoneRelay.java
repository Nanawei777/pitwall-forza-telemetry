package io.pitwall.fmtelemetry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.zip.GZIPOutputStream;

public final class IphoneRelay {
    private final RelayLaps laps;
    private final RelayDrive drive;
    private final RelayMaps maps;
    private final Map<Integer, String> tracks = catalog("fm8_tracks");
    private final Map<Integer, String> cars = catalog("fm8_cars");
    private final long started = RelayDrive.clock();

    private IphoneRelay(Path data) throws IOException {
        laps = new RelayLaps(data.resolve("laps"));
        drive = new RelayDrive(laps);
        maps = new RelayMaps();
    }

    public static void main(String[] args) {
        try {
            Map<String, String> options = new HashMap<>();
            for (String arg : args) {
                String[] pair = arg.split("=", 2);
                if (pair.length != 2 || !Set.of("--http", "--udp", "--bind", "--data").contains(pair[0])) {
                    throw new IllegalArgumentException("Options: --http=8787 --udp=5300 --bind=0.0.0.0 --data=path");
                }
                options.put(pair[0], pair[1]);
            }
            String local = System.getenv("LOCALAPPDATA");
            Path data = Path.of(options.getOrDefault("--data",
                    Path.of(local == null ? System.getProperty("user.home") : local, "Pitwall-iPhone").toString()));
            InetAddress bind = InetAddress.getByName(options.getOrDefault("--bind", "0.0.0.0"));
            new IphoneRelay(data).run(bind, port(options, "--http", 8787), port(options, "--udp", 5300));
        } catch (IOException | IllegalArgumentException error) {
            System.err.println("Pitwall could not start. " + error.getMessage());
            System.exit(1);
        }
    }

    private static int port(Map<String, String> options, String key, int fallback) {
        int result = Integer.parseInt(options.getOrDefault(key, Integer.toString(fallback)));
        if (result < 1 || result > 65535) throw new IllegalArgumentException("Invalid port " + result);
        return result;
    }

    private void run(InetAddress bind, int http, int udp) throws IOException {
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(bind, udp))) {
            HttpServer server = HttpServer.create(new InetSocketAddress(bind, http), 16);
            var workers = Executors.newFixedThreadPool(6);
            server.setExecutor(workers);
            server.createContext("/", this::serve);
            server.start();
            try {
                System.out.println("PITWALL for iPhone");
                System.out.println("Open in Safari (iPhone and this PC on the same network):");
                if (bind.isAnyLocalAddress()) {
                    for (var network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                        if (!network.isUp() || network.isLoopback()) continue;
                        for (var address : Collections.list(network.getInetAddresses())) {
                            if (address instanceof Inet4Address && !address.isLinkLocalAddress()) {
                                System.out.println("  http://" + address.getHostAddress() + ":" + http);
                            }
                        }
                    }
                    System.out.println("  Local preview: http://127.0.0.1:" + http);
                } else {
                    System.out.println("  http://" + bind.getHostAddress() + ":" + http);
                }
                System.out.println("Forza Data Out: Dash / Windows IP above / UDP " + udp);
                System.out.println("Keep this window open.");
                byte[] buffer = new byte[2048];
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                while (!socket.isClosed()) {
                    packet.setLength(buffer.length);
                    socket.receive(packet);
                    drive.accept(Telemetry.decode(buffer, packet.getLength()), packet.getLength());
                }
            } finally {
                server.stop(0);
                workers.shutdownNow();
            }
        }
    }

    private void serve(HttpExchange request) throws IOException {
        try (request) {
            try {
                String path = request.getRequestURI().getPath();
                if (request.getRequestMethod().equals("POST") && path.equals("/api/manage")) {
                    manage(request);
                    return;
                }
                if (!request.getRequestMethod().equals("GET")) {
                    respond(request, 405, Map.of("error", "Method not allowed"));
                    return;
                }
                Map<String, String> query = query(request);
                switch (path) {
                    case "/api/live" -> respond(request, 200, live(query.containsKey("demo")));
                    case "/api/laps" -> respond(request, 200, laps.list().stream().map(this::summary).toList());
                    case "/api/lap" -> review(request, id(query, "id"), id(query, "compare"));
                    case "/api/tracks" -> respond(request, 200, new TreeMap<>(tracks).entrySet().stream()
                            .map(row -> Map.of("id", row.getKey(), "name", row.getValue())).toList());
                    case "/api/track" -> respond(request, 200, maps.describe(Integer.parseInt(query.get("id")), null, 0));
                    default -> asset(request, path);
                }
            } catch (IllegalArgumentException error) {
                respond(request, 400, Map.of("error", "参数无效"));
            } catch (IOException error) {
                System.err.println("HTTP " + request.getRequestURI().getPath() + ": " + error.getMessage());
                if (request.getResponseCode() == -1) respond(request, 500, Map.of("error", "读取或保存失败"));
            } catch (RuntimeException error) {
                error.printStackTrace(System.err);
                if (request.getResponseCode() == -1) respond(request, 500, Map.of("error", "处理数据失败"));
            }
        }
    }

    private static long id(Map<String, String> query, String key) {
        return Long.parseLong(query.getOrDefault(key, "0"));
    }

    private static Map<String, String> query(HttpExchange request) {
        String raw = request.getRequestURI().getRawQuery();
        Map<String, String> values = new HashMap<>();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] parts = pair.split("=", 2);
                values.put(parts[0], parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
            }
        }
        return values;
    }

    private void manage(HttpExchange request) throws IOException {
        if (!"iphone".equals(request.getRequestHeaders().getFirst("X-Pitwall"))) {
            respond(request, 403, Map.of("error", "无效的操作来源"));
            return;
        }
        byte[] body = request.getRequestBody().readNBytes(32769);
        if (body.length > 32768) throw new IllegalArgumentException();
        String action = new String(body, StandardCharsets.UTF_8);
        if (action.equals("best")) laps.keepBest();
        else if (action.matches("record:[01]:[01]")) drive.settings(action.charAt(7) == '1', action.charAt(9) == '1');
        else if (action.matches("delete:[0-9]+(,[0-9]+)*")) {
            List<Long> ids = Arrays.stream(action.substring(7).split(",")).map(Long::parseLong).toList();
            laps.remove(ids);
        } else throw new IllegalArgumentException();
        respond(request, 200, Map.of("ok", true));
    }

    private Map<String, ?> live(boolean demo) {
        var view = drive.view();
        Telemetry f = demo ? Demo.frame(RelayDrive.clock() - started) : view.frame();
        boolean live = demo || view.live();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", demo ? "demo" : live ? "live" : f != null ? "hold" : "waiting");
        result.put("slip", demo ? f.hasTireSlip() : view.slip());
        result.put("badPacket", view.invalid());
        result.put("recording", view.recording());
        result.put("details", view.details());
        result.put("storageError", view.storageError());
        result.put("revision", view.revision());
        if (f != null) {
            result.put("track", track(f.track));
            result.put("trackId", f.track);
            result.put("car", car(f.car));
            result.put("carId", f.car);
            result.put("position", new float[]{f.positionX, f.positionZ});
            result.put("speed", f.speed);
            result.put("rpm", f.rpm);
            result.put("maxRpm", f.maxRpm);
            result.put("gear", f.gear);
            result.put("fuel", f.fuel);
            result.put("power", f.power);
            result.put("torque", f.torque);
            result.put("lap", f.lap);
            result.put("time", f.currentLap);
            result.put("previous", f.lastLap);
            result.put("best", f.bestLap);
            result.put("pedals", new float[]{f.throttle * 100f / 255, f.brake * 100f / 255});
            result.put("g", new float[]{f.lateral, f.longitudinal, f.totalG()});
            result.put("trail", demo ? List.of() : view.trail());
            result.put("wheels", Arrays.stream(f.wheels).map(w -> new float[]{w.temperature, w.treadRemaining(),
                    w.slip, w.suspension, w.onKerb ? 1 : 0}).toList());
        }
        return result;
    }

    private Map<String, ?> summary(LapTracker.Lap lap) {
        return Map.of("id", lap.id, "lap", lap.number, "trackId", lap.track, "track", track(lap.track),
                "carId", lap.car, "car", car(lap.car), "ms", lap.milliseconds, "date", lap.recordedAt,
                "samples", lap.sampleCount, "complete", lap.completeLog);
    }

    private void review(HttpExchange request, long id, long other) throws IOException {
        var lap = laps.find(id);
        if (lap == null) {
            respond(request, 404, Map.of("error", "找不到这圈记录"));
            return;
        }
        var log = laps.log(lap);
        var comparison = laps.find(other);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lap", summary(lap));
        result.put("log", detail(log));
        result.put("map", maps.describe(lap.track, log, lap.milliseconds));
        if (comparison != null && comparison.track == lap.track && comparison.id != lap.id) {
            var otherLog = laps.log(comparison);
            result.put("comparison", summary(comparison));
            result.put("other", detail(otherLog));
            if (log != null && otherLog != null) result.put("otherMeters", log.align(otherLog));
        }
        respond(request, 200, result);
    }

    private static Map<String, ?> detail(LapLog log) {
        if (log == null) return Map.of();
        List<Integer> gaps = new ArrayList<>();
        for (int i = 1; i < log.values.length; i++) if (log.hasGap(i - 1, i)) gaps.add(i);
        return Map.of("samples", log.values, "meters", log.meters, "gaps", gaps);
    }

    private String track(int id) { return tracks.getOrDefault(id, id < 0 ? "赛道未提供" : "未知赛道"); }
    private String car(int id) { return cars.getOrDefault(id, "未知车辆"); }

    private static Map<Integer, String> catalog(String name) throws IOException {
        Map<Integer, String> result = new TreeMap<>();
        try (var input = resource("/assets/" + name + ".tsv")) {
            if (input == null) throw new FileNotFoundException(name);
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                for (String row; (row = reader.readLine()) != null;) {
                    String[] split = row.split("\t", 2);
                    if (split.length == 2) result.put(Integer.parseInt(split[0]), split[1]);
                }
            }
        }
        return result;
    }

    static InputStream resource(String path) { return IphoneRelay.class.getResourceAsStream(path); }

    private static void asset(HttpExchange request, String path) throws IOException {
        if (path.equals("/")) path = "/index.html";
        String type = switch (path) {
            case "/index.html" -> "text/html; charset=utf-8";
            case "/pitwall.css" -> "text/css; charset=utf-8";
            case "/pitwall.js" -> "text/javascript; charset=utf-8";
            case "/icon.png", "/car-top/default.png" -> "image/png";
            default -> path.matches("/car-top/[0-9]+\\.png") ? "image/png" : "";
        };
        if (!type.isEmpty()) {
            try (var input = resource("/web" + path)) {
                if (input != null) {
                    send(request, 200, type, input.readAllBytes());
                    return;
                }
            }
        }
        respond(request, 404, Map.of("error", "页面不存在"));
    }

    private static void respond(HttpExchange request, int status, Object value) throws IOException {
        send(request, status, "application/json; charset=utf-8", Wire.json(value).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange request, int status, String type, byte[] bytes) throws IOException {
        var headers = request.getResponseHeaders();
        headers.set("Content-Type", type);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Cache-Control", type.startsWith("image/") ? "public, max-age=3600" : "no-store");
        headers.set("Content-Security-Policy", "default-src 'self'; img-src 'self' data: blob:; style-src 'self'; frame-ancestors 'none'");
        String encodings = request.getRequestHeaders().getFirst("Accept-Encoding");
        if (bytes.length > 4096 && !type.startsWith("image/") && encodings != null && encodings.contains("gzip")) {
            var compressed = new ByteArrayOutputStream();
            try (var gzip = new GZIPOutputStream(compressed)) { gzip.write(bytes); }
            bytes = compressed.toByteArray();
            headers.set("Content-Encoding", "gzip");
            headers.set("Vary", "Accept-Encoding");
        }
        request.sendResponseHeaders(status, bytes.length);
        request.getResponseBody().write(bytes);
    }
}
