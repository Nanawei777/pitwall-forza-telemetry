package io.pitwall.fmtelemetry;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;

final class Receiver implements AutoCloseable {
    interface Listener {
        void onListening(Receiver source);
        void onPacket(Receiver source, Telemetry frame, int bytes);
        void onError(Receiver source, String error);
    }

    private final int port;
    private final Listener listener;
    private DatagramSocket socket;
    private boolean closed;

    Receiver(int port, Listener listener) {
        this.port = port;
        this.listener = listener;
    }

    void start() {
        new Thread(this::receive, "forza-udp").start();
    }

    private void receive() {
        try (DatagramSocket input = new DatagramSocket(null)) {
            synchronized (this) {
                if (closed) return;
                socket = input;
                input.bind(new InetSocketAddress(port));
            }
            listener.onListening(this);
            byte[] buffer = new byte[1024];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            while (!input.isClosed()) {
                packet.setLength(buffer.length);
                input.receive(packet);
                int length = packet.getLength();
                listener.onPacket(this, Telemetry.decode(buffer, length), length);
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
