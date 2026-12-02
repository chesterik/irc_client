package ua.kpi.ircclient.protocol;

import java.util.Collections;
import java.util.List;

public class IrcMessage {

    private final String raw;
    private final String prefix;
    private final String command;
    private final List<String> params;

    private String sender;
    private String target;
    private String text;

    public IrcMessage(String raw, String prefix, String command, List<String> params) {
        this.raw = raw;
        this.prefix = prefix;
        this.command = command;
        this.params = Collections.unmodifiableList(params);
    }

    public String getRaw() {
        return raw;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getCommand() {
        return command;
    }

    public List<String> getParams() {
        return params;
    }

    public String getParam(int index) {
        return index >= 0 && index < params.size() ? params.get(index) : null;
    }

    public String getLastParam() {
        return params.isEmpty() ? null : params.get(params.size() - 1);
    }

    public boolean isNumeric() {
        return command.length() == 3
                && Character.isDigit(command.charAt(0))
                && Character.isDigit(command.charAt(1))
                && Character.isDigit(command.charAt(2));
    }

    public int getCode() {
        return isNumeric() ? Integer.parseInt(command) : -1;
    }

    public boolean isError() {
        int code = getCode();
        return (code >= 400 && code < 600) || code == 902 || (code >= 904 && code <= 908);
    }

    public String getNick() {
        if (prefix == null) {
            return null;
        }
        int end = prefix.indexOf('!');
        return end > 0 ? prefix.substring(0, end) : prefix;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    @Override
    public String toString() {
        return raw;
    }
}
