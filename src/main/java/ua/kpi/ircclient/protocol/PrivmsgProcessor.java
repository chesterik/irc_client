package ua.kpi.ircclient.protocol;

import ua.kpi.ircclient.service.IrcClientService;

public class PrivmsgProcessor extends IrcMessageProcessor {

    public PrivmsgProcessor(IrcClientService service) {
        super(service);
    }

    @Override
    protected boolean canProcess(IrcMessage message) {
        return "PRIVMSG".equals(message.getCommand()) && message.getParams().size() >= 2;
    }

    @Override
    protected void fillDetails(IrcMessage message) {
        message.setSender(message.getNick());
        message.setTarget(message.getParams().get(0));
        message.setText(message.getParams().get(1));
    }
}
