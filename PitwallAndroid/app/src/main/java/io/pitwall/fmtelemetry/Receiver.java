package io.pitwall.fmtelemetry;

import java.io.IOException;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;

final class Receiver implements AutoCloseable {
    interface Listener {
        void onListening(Receiver source);
        void onPacket(Receiver source, Telemetry frame, int bytes);
        void onError(Receiver source, String error);
        default void onIdle(Receiver source) {}
    }

    private final int port, game;
    private final Listener listener;
    private DatagramSocket socket;
    private boolean closed;

    Receiver(int port, Listener listener) {
        this(port,listener,0);
    }

    Receiver(int port, Listener listener,int game) {
        this.game = game;
        this.port = port;
        this.listener = listener;
    }

    void start() {
        new Thread(this::receive, "forza-udp").start();
    }

    // When switching game profiles the retired UDP thread can briefly retain the port.
    // Keep exclusive binding. Other applications must not silently share the feed.
    private DatagramSocket bind() throws IOException {
        for (int attempt = 0; ; attempt++) {
            synchronized (this) {
                if (closed) return null;
                DatagramSocket next = new DatagramSocket(null);
                try {
                    next.bind(new InetSocketAddress(port));
                    socket = next;
                    return next;
                } catch (BindException busy) {
                    next.close();
                    if (attempt >= 5) throw busy;
                } catch (IOException | RuntimeException error) {
                    next.close();
                    throw error;
                }
            }
            try {
                Thread.sleep(80);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("UDP startup interrupted", interrupted);
            }
        }
    }

    private void receive() {
        try (DatagramSocket input = bind()) {
            if (input == null) return;
            input.setSoTimeout(250);
            listener.onListening(this);
            byte[] buffer = new byte[1024];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            while (!input.isClosed()) {
                packet.setLength(buffer.length);
                try {
                    input.receive(packet);
                } catch (SocketTimeoutException timeout) {
                    listener.onIdle(this);
                    continue;
                }
                int length = packet.getLength();
                listener.onPacket(this, Telemetry.decode(buffer, length, game), length);
            }
        } catch (IOException | SecurityException error) {
            synchronized (this) {
                if (closed) return;
            }
            listener.onError(this, error.getLocalizedMessage());
        }
    }

    @Override public synchronized void close() {
        closed = true;
        if (socket != null) socket.close();
    }
}
