package com.celerio.model;

import java.time.LocalDate;

public record TaskItem(
        int id,
        String name,
        String description,
        Integer projectId,
        String projectName,
        Integer assigneeId,
        String assigneeName,
        String priority,
        String status,
        LocalDate dueDate,
        String tag
) {
}
