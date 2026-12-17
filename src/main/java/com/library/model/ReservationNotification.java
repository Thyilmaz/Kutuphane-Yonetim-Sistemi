package com.library.model;

public class ReservationNotification extends BaseNotification {
    public ReservationNotification(int userId, String message) {
        super(userId, message, "RESERVATION");
    }

    @Override
    public String formatMessage() {
        return "[REZERVASYON BİLDİRİMİ] " + message;
    }
}