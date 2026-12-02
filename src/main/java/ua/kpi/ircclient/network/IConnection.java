package ua.kpi.ircclient.network;

import java.io.IOException;

public interface IConnection {

    void connect(IrcServer server) throws IOException;

    String readLine() throws IOException;

    void sendLine(String line) throws IOException;

    boolean isConnected();

    void close();
}
