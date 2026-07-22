package com.celerio.model;

public record DashboardStats(
        int totalProjects,
        int activeTasks,
        int completedTasks,
        int pendingTasks,
        int completedProjects,
        int delayedProjects,
        int ongoingProjects,
        int averageProgress
) {
}
