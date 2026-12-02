package ua.kpi.ircclient.network.channel;

import java.io.IOException;

public interface IMessageWriter {

    void writeLine(String line) throws IOException;
}
