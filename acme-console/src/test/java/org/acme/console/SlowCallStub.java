package org.acme.console;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A CRM stand-in with two behaviours. A call on a path that contains "slow" gets its headers and a chunk of the body
 * every 100 ms (a dot), so the client never sees a silent connection, until {@link #releaseSlowCall()} ends the answer with
 * {@value #BODY}. Any other call is read and never answered.
 */
public class SlowCallStub implements QuarkusTestResourceLifecycleManager {

    static final String BODY = "done";

    private static volatile SlowCallStub current;

    private final CountDownLatch slowCallStarted = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private ServerSocket server;

    /**
     * Blocks until the stub has received the slow call.
     */
    static void awaitSlowCall() throws InterruptedException {
        current.slowCallStarted.await();
    }

    /**
     * Ends the answer of the slow call.
     */
    static void releaseSlowCall() {
        current.release.countDown();
    }

    @Override
    public Map<String, String> start() {
        current = this;
        try {
            server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread acceptor = new Thread(this::acceptLoop, "slow-stub-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
        return Map.of(
                "acme.console.crm-url", "http://localhost:" + server.getLocalPort(),
                "acme.console.timeout", "1S");
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                Thread thread = new Thread(() -> serve(socket), "slow-stub-connection");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
            String requestLine = in.readLine();
            String line;
            do {
                line = in.readLine();
            } while (line != null && !line.isEmpty());
            if (requestLine == null || !requestLine.contains("slow")) {
                while (in.readLine() != null) {
                    // read and never answer, until the client gives up
                }
                return;
            }
            slowCallStarted.countDown();
            OutputStream out = socket.getOutputStream();
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nTransfer-Encoding: chunked\r\n\r\n"
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
            while (!release.await(100, TimeUnit.MILLISECONDS)) {
                out.write("1\r\n.\r\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            out.write(("4\r\n" + BODY + "\r\n0\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            // the console closed the connection
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void stop() {
        release.countDown();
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
