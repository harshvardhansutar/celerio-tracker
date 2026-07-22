package com.celerio.model;

public record Session(UserAccount user) {
    public Role role() {
        return user.role();
    }
}
