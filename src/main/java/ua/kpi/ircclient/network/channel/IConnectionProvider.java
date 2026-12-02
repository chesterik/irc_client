package ua.kpi.ircclient.network.channel;

import ua.kpi.ircclient.network.IConnection;

import java.io.InputStream;
import java.io.OutputStream;

public interface IConnectionProvider {

    IConnection createConnection();

    IMessageReader createReader(InputStream in);

    IMessageWriter createWriter(OutputStream out);
}
