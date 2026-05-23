package com.leavemanager.leave.dto;

import java.io.Serializable;
import java.time.LocalDateTime;

public class NotificationEvent implements Serializable {
    private String recipientId;
    private String recipientEmail;
    private String subject;
    private String message;
    private String type;
    private LocalDateTime timestamp;

    public NotificationEvent() {}

    public NotificationEvent(String recipientId, String recipientEmail, String subject,
                              String message, String type) {
        this.recipientId = recipientId;
        this.recipientEmail = recipientEmail;
        this.subject = subject;
        this.message = message;
        this.type = type;
        this.timestamp = LocalDateTime.now();
    }

    public String getRecipientId() { return recipientId; }
    public void setRecipientId(String recipientId) { this.recipientId = recipientId; }
    public String getRecipientEmail() { return recipientEmail; }
    public void setRecipientEmail(String recipientEmail) { this.recipientEmail = recipientEmail; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }
}
