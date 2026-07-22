# Celerio Tracker

> A polished JavaFX desktop application for managing teams, projects, and tasks.

![Java](https://img.shields.io/badge/Java-17-blue.svg)
![JavaFX](https://img.shields.io/badge/JavaFX-21-3C8DBC.svg)
![SQLite](https://img.shields.io/badge/Database-SQLite-003B57.svg)
![License](https://img.shields.io/badge/Status-Local%20Desktop%20App-success.svg)

## Overview

Celerio Tracker is a local desktop prototype for the Celerio team project and task management platform. It combines a clean JavaFX interface with SQLite persistence, BCrypt password hashing, and role-based access control to provide a straightforward but secure workspace for managing day-to-day project activity.

## Key Features

- Modern JavaFX desktop UI
- Local SQLite database at `data/celerio.db`
- BCrypt-secured authentication
- Role-based access for different user types
- Programmatic UI composition in Java
- Lightweight setup with Maven

## Access

Use the bootstrap account below to sign in for the first time:

```text
Email: admin@celerio.local
Password: admin123
```

## Roles

| Role | Access |
| --- | --- |
| `ADMIN` | Manage users, projects, and tasks |
| `MANAGER` | Manage projects and tasks |
| `MEMBER` | Manage tasks |
| `VIEWER` | Read-only access |

## Quick Start

### Run locally

```powershell
mvn javafx:run
```

### Build the application

```powershell
mvn package
```

## Project Layout

| Path | Purpose |
| --- | --- |
| `src/main/java/com/celerio/CelerioApp.java` | Application entry point and UI composition |
| `src/main/resources/com/celerio/styles.css` | Application styling |
| `data/celerio.db` | Local SQLite database |

## Requirements

- JDK 17 or newer
- Maven 3.x
- A Windows desktop environment for running the JavaFX app locally

## Notes

- The application is intended to run locally as a desktop app.
- If the database file does not exist, it will be created in the `data` directory when the app runs.


![alt text](image.png)

![alt text](image-1.png)