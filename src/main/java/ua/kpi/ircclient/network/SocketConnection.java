package ua.kpi.ircclient.network;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.network.channel.IConnectionProvider;
import ua.kpi.ircclient.network.channel.IMessageReader;
import ua.kpi.ircclient.network.channel.IMessageWriter;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

public class SocketConnection implements IConnection {

    static final int connect_timeout = 10_000;

    private final IConnectionProvider provider;
    private Socket socket;
    private IMessageReader reader;
    private IMessageWriter writer;

    public SocketConnection(IConnectionProvider provider) {
        this.provider = provider;
    }

    @Override
    public void connect(IrcServer server) throws IOException {
        socket = new Socket();
        try {
            socket.setKeepAlive(true);
            socket.connect(new InetSocketAddress(server.getHost(), server.getPort()), connect_timeout);
            reader = provider.createReader(socket.getInputStream());
            writer = provider.createWriter(socket.getOutputStream());
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    @Override
    public String readLine() throws IOException {
        if (reader == null) {
            throw new IOException(tr("З'єднання не встановлено"));
        }
        return reader.readLine();
    }

    @Override
    public void sendLine(String line) throws IOException {
        if (writer == null || !isConnected()) {
            throw new IOException(tr("З'єднання з сервером закрито"));
        }
        writer.writeLine(line);
    }

    @Override
    public boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    @Override
    public void close() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }
}
