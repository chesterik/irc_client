package ua.kpi.ircclient.network.channel;

import ua.kpi.ircclient.network.IConnection;
import ua.kpi.ircclient.network.TlsSocketConnection;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class TlsConnectionProvider implements IConnectionProvider {

    @Override
    public IConnection createConnection() {
        return new TlsSocketConnection(this);
    }

    @Override
    public IMessageReader createReader(InputStream in) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        return reader::readLine;
    }

    @Override
    public IMessageWriter createWriter(OutputStream out) {
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        return line -> {
            synchronized (writer) {
                writer.write(line);
                writer.write("\r\n");
                writer.flush();
            }
        };
    }
}
