package ua.kpi.ircclient.network.channel;

import java.io.IOException;


public interface IMessageReader {

    String readLine() throws IOException;
}
