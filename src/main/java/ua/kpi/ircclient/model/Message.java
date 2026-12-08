package ua.kpi.ircclient.model;

import java.time.LocalDateTime;

public class Message {

    private long id;
    private long profileId;
    private String target;
    private String sender;
    private String text;
    private String type;
    private LocalDateTime sentAt;
    private boolean delivered;

    public Message() {
    }

    public Message(long profileId, String target, String sender, String text,
                   String type, LocalDateTime sentAt, boolean delivered) {
        this.profileId = profileId;
        this.target = target;
        this.sender = sender;
        this.text = text;
        this.type = type;
        this.sentAt = sentAt;
        this.delivered = delivered;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getProfileId() {
        return profileId;
    }

    public void setProfileId(long profileId) {
        this.profileId = profileId;
    }

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public boolean isDelivered() {
        return delivered;
    }

    public void setDelivered(boolean delivered) {
        this.delivered = delivered;
    }
}
