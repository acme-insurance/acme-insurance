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
 * time to live. macOS only has 127.0.0.1 on its loopback interface, so the old and the new address are the same one, and
 * the stub tells them apart by the DNS lookups: after {@link #moveToNewAddress()}, a connection reaches the new address
 * only if the console asked for the address again after the move. Any other connection reaches the old one, which accepts
 * connections but never answers. {@link #silenceBoth()} makes the new one silent too, like an application that does not
 * answer.
 */
public class MovingHostStub implements QuarkusTestResourceLifecycleManager {

    static final String HOST = "crm.acme.test";

    private static final byte[] ANSWER = ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}")
            .getBytes(StandardCharsets.UTF_8);

    private static volatile MovingHostStub current;

    private final AtomicInteger requests = new AtomicInteger();
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private volatile boolean moved;
    private volatile boolean resolvedSinceMove;
    private volatile boolean silent;
    private DatagramSocket dns;
    private ServerSocket server;

    /**
     * From now on the application answers only the connections opened after a new lookup of the host name.
     */
    static void moveToNewAddress() {
        current.resolvedSinceMove = false;
        current.moved = true;
    }

    /**
     * Back to the start: the application did not move, and it answers.
     */
    static void reset() {
        current.moved = false;
        current.resolvedSinceMove = false;
        current.silent = false;
        current.requests.set(0);
    }

    /**
     * Makes the application stop answering at either address.
     */
    static void silenceBoth() {
        current.silent = true;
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
            server = new ServerSocket(0, 50, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        daemon("moving-host-dns", this::dnsLoop);
        daemon("moving-host-accept", this::acceptLoop);
        return Map.of(
                "acme.console.crm-url", "http://" + HOST + ":" + server.getLocalPort(),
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
            byte[] answer = {(byte) 0xc0, 0x0c, 0, 1, 0, 1, 0, 0, 0x02, 0x58, 0, 4, 127, 0, 0, 1};
            System.arraycopy(answer, 0, reply, end, answer.length);
            resolvedSinceMove = moved;
        }
        return reply;
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                boolean toNewAddress = resolvedSinceMove;
                daemon("moving-host-connection", () -> serve(socket, toNewAddress));
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket, boolean toNewAddress) {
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
                if (!silent && (!moved || toNewAddress)) {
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
        try {
            server.close();
        } catch (IOException ignored) {
            // closing anyway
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
