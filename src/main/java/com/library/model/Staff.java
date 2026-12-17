package com.library.model;

public class Staff extends BaseUser {
    public Staff(int id, String userNumber, String fullName, String email, String phone) {
        super(id, userNumber, fullName, email, phone, "STAFF");
    }

    @Override
    public boolean canManageInventory() {
        return true;
    }

    @Override
    public String getDashboardTitle() {
        return "Personel Yönetim Paneli - " + fullName;
    }
}