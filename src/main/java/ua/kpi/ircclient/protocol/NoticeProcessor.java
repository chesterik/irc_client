package ua.kpi.ircclient.protocol;

import ua.kpi.ircclient.service.IrcClientService;

import java.util.List;
import java.util.Set;

public class NoticeProcessor extends IrcMessageProcessor {

    private static final Set<String> COMMANDS = Set.of(
            "NOTICE", "JOIN", "PART", "QUIT", "NICK", "KICK", "MODE", "TOPIC",
            "INVITE", "ERROR", "CAP", "AUTHENTICATE");

    public NoticeProcessor(IrcClientService service) {
        super(service);
    }

    @Override
    protected boolean canProcess(IrcMessage message) {
        return COMMANDS.contains(message.getCommand());
    }

    @Override
    protected void fillDetails(IrcMessage message) {
        String nick = message.getNick();
        message.setSender(nick != null ? nick : "server");

        List<String> params = message.getParams();
        switch (message.getCommand()) {
            case "QUIT", "ERROR", "AUTHENTICATE", "NICK" -> {
                message.setTarget(null);
                message.setText(params.isEmpty() ? "" : params.get(0));
            }
            case "MODE" -> {
                message.setTarget(message.getParam(0));
                message.setText(params.size() > 1 ? String.join(" ", params.subList(1, params.size())) : "");
            }
            default -> {
                message.setTarget(message.getParam(0));
                message.setText(params.size() > 1 ? params.get(params.size() - 1) : "");
            }
        }
    }
}
