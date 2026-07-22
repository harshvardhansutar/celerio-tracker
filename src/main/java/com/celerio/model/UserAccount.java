package com.celerio.model;

public record UserAccount(
        int id,
        String name,
        String username,
        String email,
        Role role,
        String title,
        boolean active
) {
    public String initials() {
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isBlank()) {
            return "?";
        }
        if (parts.length == 1) {
            return parts[0].substring(0, 1).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }
}
