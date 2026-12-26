package com.college.icrs.model;

import java.util.Locale;

public enum Role {
    STUDENT,
    FACULTY,
    ADMIN;

    /** How a person is referred to in text sent to the model, which must not carry names or addresses. */
    public String label() {
        return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
    }
}
