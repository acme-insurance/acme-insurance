package org.acme.console;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A CRM stand-in that can "move": after {@link #moveAway()}, every connection opened before that call keeps
 * accepting requests but never answers, like an old network address that does not answer. A new connection is
 * answered normally, like the new address.
 */
public class StaleConnectionStub implements QuarkusTestResourceLifecycleManager {

    private static final byte[] ANSWER = ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}")
            .getBytes(StandardCharsets.UTF_8);

    private static volatile StaleConnectionStub current;

    private final List<Connection> connections = new CopyOnWriteArrayList<>();
    private ServerSocket server;

    /**
     * Makes every connection open now stop answering.
     */
    static void moveAway() {
        current.connections.forEach(connection -> connection.silent.set(true));
    }

    @Override
    public Map<String, String> start() {
        current = this;
        try {
            server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread acceptor = new Thread(this::acceptLoop, "stale-stub-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
        return Map.of(
                "acme.console.crm-url", "http://localhost:" + server.getLocalPort(),
                "acme.console.timeout", "1S");
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Connection connection = new Connection(server.accept());
                connections.add(connection);
                Thread thread = new Thread(connection::serve, "stale-stub-connection");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    @Override
    public void stop() {
        try {
            server.close();
        } catch (IOException ignored) {
            // closing anyway
        }
        connections.forEach(Connection::close);
    }

    private static final class Connection {
        final Socket socket;
        final AtomicBoolean silent = new AtomicBoolean();

        Connection(Socket socket) {
            this.socket = socket;
        }

        void serve() {
            try (socket) {
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
                while (true) {
                    String line;
                    do {
                        line = in.readLine();
                        if (line == null) {
                            return;
                        }
                    } while (!line.isEmpty());
                    if (!silent.get()) {
                        socket.getOutputStream().write(ANSWER);
                        socket.getOutputStream().flush();
                    }
                }
            } catch (IOException e) {
                // the console or the test closed the connection
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // closing anyway
            }
        }
    }
}
