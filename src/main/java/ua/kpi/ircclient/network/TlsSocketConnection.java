package ua.kpi.ircclient.network;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.network.channel.IConnectionProvider;
import ua.kpi.ircclient.network.channel.IMessageReader;
import ua.kpi.ircclient.network.channel.IMessageWriter;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

public class TlsSocketConnection implements IConnection {

    private final IConnectionProvider provider;
    private SSLSocket socket;
    private IMessageReader reader;
    private IMessageWriter writer;

    public TlsSocketConnection(IConnectionProvider provider) {
        this.provider = provider;
    }

    @Override
    public void connect(IrcServer server) throws IOException {
        Socket raw = new Socket();
        try {
            raw.setKeepAlive(true);
            raw.connect(new InetSocketAddress(server.getHost(), server.getPort()),
                    SocketConnection.connect_timeout);

            SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            socket = (SSLSocket) sslFactory.createSocket(raw, server.getHost(), server.getPort(), true);
            SSLParameters parameters = socket.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(parameters);

            socket.setSoTimeout(SocketConnection.connect_timeout);
            socket.startHandshake();
            socket.setSoTimeout(0);

            reader = provider.createReader(socket.getInputStream());
            writer = provider.createWriter(socket.getOutputStream());
        } catch (IOException e) {
            close();
            raw.close();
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
