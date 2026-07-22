package com.celerio.model;

public enum Role {
    ADMIN,
    MANAGER,
    MEMBER,
    VIEWER;

    public boolean canManageUsers() {
        return this == ADMIN;
    }

    public boolean canManageProjects() {
        return this == ADMIN || this == MANAGER;
    }

    public boolean canManageTasks() {
        return this == ADMIN || this == MANAGER || this == MEMBER;
    }

    public String label() {
        return switch (this) {
            case ADMIN -> "Admin";
            case MANAGER -> "Project Manager";
            case MEMBER -> "Team Member";
            case VIEWER -> "Viewer";
        };
    }
}
