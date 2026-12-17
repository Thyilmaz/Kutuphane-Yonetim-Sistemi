package com.library.model;

public abstract class BaseUser {
    protected int id;
    protected String userNumber;
    protected String fullName;
    protected String email;
    protected String phone;
    protected String role;

    public BaseUser(int id, String userNumber, String fullName, String email, String phone, String role) {
        this.id = id;
        this.userNumber = userNumber;
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.role = role;
    }

    public abstract boolean canManageInventory();
    public abstract String getDashboardTitle();

    public int getId() { return id; }
    public String getUserNumber() { return userNumber; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getRole() { return role; }
}