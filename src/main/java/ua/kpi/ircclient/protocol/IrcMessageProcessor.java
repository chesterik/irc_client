package ua.kpi.ircclient.protocol;

import ua.kpi.ircclient.service.IrcClientService;

import java.util.ArrayList;
import java.util.List;

public abstract class IrcMessageProcessor {

    private static final int max_params = 15;

    protected final IrcClientService service;

    protected IrcMessageProcessor(IrcClientService service) {
        this.service = service;
    }

    public final boolean process(String rawLine) {
        IrcMessage message = parse(rawLine);
        if (message == null || !canProcess(message)) {
            return false;
        }
        fillDetails(message);
        deliver(message);
        return true;
    }

    protected IrcMessage parse(String rawLine) {
        if (rawLine == null || rawLine.isBlank()) {
            return null;
        }
        String rest = rawLine;
        String prefix = null;

        if (rest.startsWith(":")) {
            int space = rest.indexOf(' ');
            if (space < 0) {
                return null;
            }
            prefix = rest.substring(1, space);
            rest = rest.substring(space + 1);
        }

        int space = rest.indexOf(' ');
        String command = (space < 0 ? rest : rest.substring(0, space)).toUpperCase();
        rest = space < 0 ? "" : rest.substring(space + 1);

        List<String> params = new ArrayList<>();
        while (!rest.isEmpty() && params.size() < max_params) {
            if (rest.startsWith(":") || params.size() == max_params - 1) {
                params.add(rest.startsWith(":") ? rest.substring(1) : rest);
                break;
            }
            space = rest.indexOf(' ');
            if (space < 0) {
                params.add(rest);
                break;
            }
            params.add(rest.substring(0, space));
            rest = rest.substring(space + 1);
        }
        return new IrcMessage(rawLine, prefix, command, params);
    }

    protected abstract boolean canProcess(IrcMessage message);

    protected abstract void fillDetails(IrcMessage message);

    protected void deliver(IrcMessage message) {
        service.onMessageReceived(message);
    }
}
