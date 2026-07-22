package com.celerio.model;

import java.time.LocalDate;

public record Project(
        int id,
        String name,
        String description,
        int managerId,
        String managerName,
        LocalDate dueDate,
        String priority,
        String status,
        int progress,
        int members,
        boolean archived
) {
}
