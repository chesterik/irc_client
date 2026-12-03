package ua.kpi.ircclient.operation;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.network.ConnectionManager;
import ua.kpi.ircclient.network.IConnection;

import java.io.IOException;

public class OperationDispatcher {

    private final ConnectionManager connectionManager;

    public OperationDispatcher(ConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    public void dispatch(SingleOperation operation) throws IOException {
        operation.execute(activeConnection());
    }

    public void dispatchRaw(String line) throws IOException {
        activeConnection().sendLine(line);
    }

    private IConnection activeConnection() throws IOException {
        IConnection connection = connectionManager.getConnection();
        if (connection == null || !connection.isConnected()) {
            throw new IOException(tr("Немає активного з'єднання з сервером"));
        }
        return connection;
    }
}
