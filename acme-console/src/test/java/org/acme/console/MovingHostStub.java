package org.acme.console;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A CRM stand-in behind a host name whose address can change. A small DNS server answers for {@value #HOST} with a long
 * time to live, first with the old address (127.0.0.1), then, after {@link #moveToNewAddress()}, with the new one
 * (127.0.0.2). Both addresses listen on the same port. The old one answers until the move, then accepts connections but never answers. The new one
 * answers every call. {@link #silenceBoth()} makes the new one silent too, like an application that does not answer.
 */
public class MovingHostStub implements QuarkusTestResourceLifecycleManager {

    static final String HOST = "crm.acme.test";

    private static final byte[] ANSWER = ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}")
            .getBytes(StandardCharsets.UTF_8);

    private static volatile MovingHostStub current;

    private final AtomicInteger requests = new AtomicInteger();
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private volatile byte[] address = {127, 0, 0, 1};
    private volatile boolean oldAddressSilent;
    private volatile boolean newAddressSilent;
    private DatagramSocket dns;
    private ServerSocket oldServer;
    private ServerSocket newServer;

    /**
     * From now on the host name resolves to the new address, and the old address does not answer.
     */
    static void moveToNewAddress() {
        current.address = new byte[] {127, 0, 0, 2};
        current.oldAddressSilent = true;
    }

    /**
     * Back to the start: the host name resolves to the old address, and both addresses answer.
     */
    static void reset() {
        current.address = new byte[] {127, 0, 0, 1};
        current.oldAddressSilent = false;
        current.newAddressSilent = false;
        current.requests.set(0);
    }

    /**
     * Makes the new address stop answering too.
     */
    static void silenceBoth() {
        current.oldAddressSilent = true;
        current.newAddressSilent = true;
    }

    /**
     * Number of requests received on either address since {@link #reset()}.
     */
    static int requests() {
        return current.requests.get();
    }

    @Override
    public Map<String, String> start() {
        current = this;
        try {
            dns = new DatagramSocket(0, InetAddress.getLoopbackAddress());
            oldServer = new ServerSocket(0, 50, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}));
            newServer = new ServerSocket(oldServer.getLocalPort(), 50, InetAddress.getByAddress(new byte[] {127, 0, 0, 2}));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        daemon("moving-host-dns", this::dnsLoop);
        daemon("moving-host-old", () -> acceptLoop(oldServer, true));
        daemon("moving-host-new", () -> acceptLoop(newServer, false));
        return Map.of(
                "acme.console.crm-url", "http://" + HOST + ":" + oldServer.getLocalPort(),
                "acme.console.timeout", "1S",
                "quarkus.vertx.resolver.servers", "127.0.0.1:" + dns.getLocalPort());
    }

    private static void daemon(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    private void dnsLoop() {
        byte[] buffer = new byte[512];
        while (!dns.isClosed()) {
            try {
                DatagramPacket query = new DatagramPacket(buffer, buffer.length);
                dns.receive(query);
                byte[] reply = reply(buffer, query.getLength());
                dns.send(new DatagramPacket(reply, reply.length, query.getSocketAddress()));
            } catch (IOException e) {
                return;
            }
        }
    }

    private byte[] reply(byte[] query, int length) {
        int end = 12;
        while (query[end] != 0) {
            end += query[end] + 1;
        }
        end += 5;
        boolean typeA = query[end - 4] == 0 && query[end - 3] == 1;
        byte[] reply = new byte[end + (typeA ? 16 : 0)];
        System.arraycopy(query, 0, reply, 0, end);
        reply[2] = (byte) 0x81;
        reply[3] = (byte) 0x80;
        reply[6] = 0;
        reply[7] = (byte) (typeA ? 1 : 0);
        reply[8] = 0;
        reply[9] = 0;
        reply[10] = 0;
        reply[11] = 0;
        if (typeA) {
            byte[] answer = {(byte) 0xc0, 0x0c, 0, 1, 0, 1, 0, 0, 0x02, 0x58, 0, 4, 0, 0, 0, 0};
            System.arraycopy(address, 0, answer, 12, 4);
            System.arraycopy(answer, 0, reply, end, answer.length);
        }
        return reply;
    }

    private void acceptLoop(ServerSocket server, boolean old) {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                daemon("moving-host-connection", () -> serve(socket, old));
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket, boolean old) {
        try (socket) {
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
            while (true) {
                String line = in.readLine();
                if (line == null) {
                    return;
                }
                if (!line.isEmpty()) {
                    continue;
                }
                requests.incrementAndGet();
                if (old ? !oldAddressSilent : !newAddressSilent) {
                    socket.getOutputStream().write(ANSWER);
                    socket.getOutputStream().flush();
                }
            }
        } catch (IOException e) {
            // the console or the test closed the connection
        }
    }

    @Override
    public void stop() {
        dns.close();
        for (ServerSocket server : new ServerSocket[] {oldServer, newServer}) {
            try {
                server.close();
            } catch (IOException ignored) {
                // closing anyway
            }
        }
        sockets.forEach(socket -> {
            try {
                socket.close();
            } catch (IOException ignored) {
                // closing anyway
            }
        });
    }
}
