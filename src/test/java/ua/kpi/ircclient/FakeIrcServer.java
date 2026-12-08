package ua.kpi.ircclient;

import static org.junit.jupiter.api.Assertions.fail;

import ua.kpi.ircclient.protocol.IrcMessage;
import ua.kpi.ircclient.service.IMessageHandler;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class FakeIrcServer implements AutoCloseable {

    private final ServerSocket server;
    private final BlockingQueue<Client> accepted = new LinkedBlockingQueue<>();

    public FakeIrcServer() throws IOException {
        this(new ServerSocket(0, 50, InetAddress.getLoopbackAddress()));
    }

    public FakeIrcServer(ServerSocket server) {
        this.server = server;
        background(() -> {
            while (!server.isClosed()) {
                accepted.add(new Client(server.accept()));
            }
        });
    }

    public int port() {
        return server.getLocalPort();
    }

    public Client poll(Duration timeout) throws InterruptedException {
        return accepted.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    public Client accept(Duration timeout) throws InterruptedException {
        Client client = poll(timeout);
        return client != null ? client : fail("Клієнт не підключився до тестового сервера");
    }

    @Override
    public void close() throws IOException {
        server.close();
    }

    public static final class Client {
        private final Socket socket;
        public final BlockingQueue<String> lines = new LinkedBlockingQueue<>();

        Client(Socket socket) {
            this.socket = socket;
            background(() -> {
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                for (String line; (line = in.readLine()) != null; ) {
                    lines.add(line);
                    if (line.startsWith("QUIT")) {
                        close();
                    }
                }
            });
        }

        public synchronized void send(String line) throws IOException {
            OutputStream out = socket.getOutputStream();
            out.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        public String expect(String prefix) throws InterruptedException {
            for (String line; (line = lines.poll(5, TimeUnit.SECONDS)) != null; ) {
                if (line.startsWith(prefix)) {
                    return line;
                }
            }
            return fail("Сервер не отримав рядок «" + prefix + "»");
        }

        public void close() throws IOException {
            socket.close();
        }
    }


    public static final class Ui implements IMessageHandler {
        public final List<IrcMessage> messages = new CopyOnWriteArrayList<>();
        public final List<String> states = new CopyOnWriteArrayList<>();

        @Override
        public void onMessage(IrcMessage message) {
            messages.add(message);
        }

        @Override
        public void onConnectionStateChanged(boolean connected, String status) {
            states.add(status);
        }

        @Override
        public void onError(String error) {
        }

        public void awaitState(String text, Duration timeout) {
            await(() -> states.stream().anyMatch(s -> s.contains(text)), timeout, "Немає стану «" + text + "»: " + states);
        }
    }

    public static void await(BooleanSupplier condition, Duration timeout, String message) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail(message);
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                fail("Очікування перервано");
            }
        }
    }

    private interface IoTask {
        void run() throws IOException;
    }

    private static void background(IoTask task) {
        Thread thread = new Thread(() -> {
            try {
                task.run();
            } catch (IOException ignored) {
            }
        });
        thread.setDaemon(true);
        thread.start();
    }
}
