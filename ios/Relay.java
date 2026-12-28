import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

// Optional, read-only LAN transport for iOS Safari. Nothing in the native app uses it.
public final class Relay {
    private static final Set<BlockingQueue<String>> streams = ConcurrentHashMap.newKeySet();
    private static Path web;
    private static int port;
    private static String code;
    private static void serve(HttpExchange ex) throws IOException {
        try (ex) {
            String url = ex.getRequestURI().getPath();
            String prefix = "/" + code + "/";
            if (!"GET".equals(ex.getRequestMethod()) || !url.startsWith(prefix)) {
                ex.sendResponseHeaders(404,-1); return;
            }
            String name = url.substring(prefix.length());
            if (name.isEmpty()) name = "index.html";
            Headers headers = ex.getResponseHeaders();
            headers.add("Referrer-Policy","no-referrer");
            headers.add("X-Content-Type-Options","nosniff");
            headers.add("X-Frame-Options","DENY");
            if (name.equals("dash")) {
                if (streams.size() >= 8) {ex.sendResponseHeaders(503,-1); return;}
                headers.add("Content-Type","text/event-stream");
                headers.add("Cache-Control","no-store");
                ex.sendResponseHeaders(200,0);
                BlockingQueue<String> q = new ArrayBlockingQueue<>(60);
                streams.add(q);
                try (OutputStream out=ex.getResponseBody()) {
                    String info = "event: info\ndata: {\"port\":"+port+",\"host\":\""+ex.getLocalAddress().getAddress().getHostAddress()+"\"}\n\n";
                    out.write(info.getBytes(StandardCharsets.UTF_8));out.flush();
                    while (true) {
                        String data = q.poll(4,TimeUnit.SECONDS);
                        out.write((data == null ? ": ping\n\n":"data: "+data+"\n\n").getBytes(StandardCharsets.US_ASCII));
                        out.flush();
                    }
                } catch(InterruptedException e) {Thread.currentThread().interrupt();}
                finally {streams.remove(q);}
                return;
            }
            if (!name.matches("(?:cars/)?[a-zA-Z0-9_-]+\\.(js|html|css|png)") || !Files.isRegularFile(web.resolve(name))) {
                ex.sendResponseHeaders(404,-1);return;
            }
            Path file=web.resolve(name);
            String type = name.endsWith(".js")?"text/javascript":name.endsWith(".png")?"image/png":name.endsWith(".html")?"text/html":"text/css";
            headers.add("Content-Type",type+(type.startsWith("text/")?"; charset=utf-8":""));
            ex.sendResponseHeaders(200,Files.size(file));Files.copy(file,ex.getResponseBody());
        }
    }
    public static void main(String[] args) throws Exception {
        port = args.length>0?Integer.parseInt(args[0]):5300;
        int http = args.length>1?Integer.parseInt(args[1]):8787;
        String host=args.length>2&&args[2].equals("--local")?"127.0.0.1":"0.0.0.0";
        web=Path.of("Web").toAbsolutePath();
        if(!Files.isRegularFile(web.resolve("index.html")))throw new IOException("Start inside ios/ with Web/ present.");
        code=HexFormat.of().formatHex(new SecureRandom().generateSeed(12));
        try (DatagramSocket udp = new DatagramSocket(new InetSocketAddress(host,port))) {
            HttpServer srv=HttpServer.create(new InetSocketAddress(host,http),16);
            srv.createContext("/", Relay::serve);srv.setExecutor(Executors.newFixedThreadPool(16));srv.start();
            System.out.println("Pitwall 2.10.1   N4 / Data Out UDP "+port+"   Dash / Car Dash");
            for(NetworkInterface net:Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if(!net.isUp())continue;
                for(InetAddress ip:Collections.list(net.getInetAddresses()))if(ip instanceof Inet4Address && (ip.isLoopbackAddress()||ip.isSiteLocalAddress()&&host.equals("0.0.0.0")))
                    System.out.println("Safari   http://"+ip.getHostAddress()+":"+http+"/"+code+"/");
            }
            System.out.println("Keep this console open. Ctrl+C to stop.");
            byte[] buf=new byte[512];
            while(true){
                DatagramPacket p=new DatagramPacket(buf,buf.length);udp.receive(p);
                int len=p.getLength();
                if(len!=311&&len!=331&&len!=324)continue;
                String packet=Base64.getEncoder().encodeToString(Arrays.copyOf(buf,len));
                for(BlockingQueue<String> q:streams)if(!q.offer(packet)){q.poll();q.offer(packet);}
            }
        }
    }
}
