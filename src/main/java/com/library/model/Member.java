package com.library.model;

public class Member extends BaseUser {
    public Member(int id, String userNumber, String fullName, String email, String phone) {
        super(id, userNumber, fullName, email, phone, "MEMBER");
    }

    @Override
    public boolean canManageInventory() {
        return false;
    }

    @Override
    public String getDashboardTitle() {
        return "Üye Paneli - " + fullName;
    }
}