package ua.kpi.ircclient.service;

import ua.kpi.ircclient.protocol.IrcMessage;

public interface IMessageHandler {

    void onMessage(IrcMessage message);

    void onConnectionStateChanged(boolean connected, String status);

    void onError(String error);
}
