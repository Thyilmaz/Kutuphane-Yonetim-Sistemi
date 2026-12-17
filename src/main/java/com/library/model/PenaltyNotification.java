package com.library.model;

public class PenaltyNotification extends BaseNotification {
    public PenaltyNotification(int userId, String message) {
        super(userId, message, "PENALTY");
    }

    @Override
    public String formatMessage() {
        return "[GECİKME CEZASI] " + message;
    }
}