package ua.kpi.ircclient.network;

public final class ConnectionManager {

    private static volatile ConnectionManager instance;

    private IConnection connection;

    private ConnectionManager() {
    }

    public static ConnectionManager getInstance() {
        if (instance == null) {
            synchronized (ConnectionManager.class) {
                if (instance == null) {
                    instance = new ConnectionManager();
                }
            }
        }
        return instance;
    }

    public synchronized void setConnection(IConnection connection) {
        if (this.connection != null && this.connection != connection) {
            this.connection.close();
        }
        this.connection = connection;
    }

    public synchronized IConnection getConnection() {
        return connection;
    }

    public synchronized boolean isConnected() {
        return connection != null && connection.isConnected();
    }

    public synchronized void disconnect() {
        if (connection != null) {
            connection.close();
            connection = null;
        }
    }
}
