package com.library.pattern.factory;

import com.library.model.BaseUser;
import com.library.model.Member;
import com.library.model.Staff;

public class UserFactory {
    public static BaseUser createUser(int id, String userNumber, String fullName,
                                      String email, String phone, String role) {
        if ("STAFF".equalsIgnoreCase(role)) {
            return new Staff(id, userNumber, fullName, email, phone);
        }
        return new Member(id, userNumber, fullName, email, phone);
    }
}