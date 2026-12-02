package ua.kpi.ircclient.network;

public class IrcServer {

    private final String host;
    private final int port;

    public IrcServer(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    @Override
    public String toString() {
        return host + ":" + port;
    }
}
