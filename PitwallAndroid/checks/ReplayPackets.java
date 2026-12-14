import java.io.*;
import java.net.*;

// Isolated emulator test driver. Never bundled with the app.
public final class ReplayPackets {
    public static void main(String[] args) throws Exception {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(args[0])));
             DatagramSocket socket = new DatagramSocket()) {
            int delay = Integer.parseInt(args[1]);
            InetAddress address = InetAddress.getByName("127.0.0.1");
            while (in.available() > 0) {
                byte[] frame = new byte[in.readUnsignedShort()];
                in.readFully(frame);
                socket.send(new DatagramPacket(frame,frame.length,address,5300));
                Thread.sleep(delay);
            }
        }
    }
}
