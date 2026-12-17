package com.library.model;

public abstract class BaseNotification {
    protected int userId;
    protected String message;
    protected String type;

    public BaseNotification(int userId, String message, String type) {
        this.userId = userId;
        this.message = message;
        this.type = type;
    }

    public abstract String formatMessage();

    public int getUserId() { return userId; }
    public String getType() { return type; }
}