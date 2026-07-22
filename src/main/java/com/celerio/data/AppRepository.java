package com.celerio.data;

import com.celerio.model.DashboardStats;
import com.celerio.model.Project;
import com.celerio.model.Role;
import com.celerio.model.TaskItem;
import com.celerio.model.UserAccount;
import com.celerio.security.Passwords;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AppRepository {
    private static final String DB_URL = "jdbc:sqlite:data/celerio.db";

    public void initialize() {
        try {
            Files.createDirectories(Path.of("data"));
            try (Connection connection = connect(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS users (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL,
                            username TEXT,
                            email TEXT NOT NULL,
                            password_hash TEXT NOT NULL,
                            role TEXT NOT NULL,
                            title TEXT NOT NULL DEFAULT '',
                            active INTEGER NOT NULL DEFAULT 1,
                            created_at TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS projects (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL,
                            description TEXT NOT NULL DEFAULT '',
                            manager_id INTEGER NOT NULL,
                            due_date TEXT,
                            priority TEXT NOT NULL DEFAULT 'Medium',
                            status TEXT NOT NULL,
                            progress INTEGER NOT NULL DEFAULT 0,
                            members INTEGER NOT NULL DEFAULT 1,
                            archived INTEGER NOT NULL DEFAULT 0,
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL,
                            FOREIGN KEY(manager_id) REFERENCES users(id)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS tasks (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL,
                            description TEXT NOT NULL DEFAULT '',
                            project_id INTEGER,
                            assignee_id INTEGER,
                            priority TEXT NOT NULL,
                            status TEXT NOT NULL,
                            due_date TEXT,
                            tag TEXT NOT NULL DEFAULT '',
                            created_by INTEGER NOT NULL,
                            created_at TEXT NOT NULL,
                            updated_at TEXT NOT NULL,
                            FOREIGN KEY(project_id) REFERENCES projects(id),
                            FOREIGN KEY(assignee_id) REFERENCES users(id),
                            FOREIGN KEY(created_by) REFERENCES users(id)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS team_members (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            user_id INTEGER NOT NULL UNIQUE,
                            created_at TEXT NOT NULL,
                            FOREIGN KEY(user_id) REFERENCES users(id)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS activity (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            user_id INTEGER,
                            event TEXT NOT NULL,
                            created_at TEXT NOT NULL,
                            FOREIGN KEY(user_id) REFERENCES users(id)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS app_settings (
                            key TEXT PRIMARY KEY,
                            value TEXT NOT NULL
                        )
                        """);
                migrate(statement);
            }
            ensureBootstrapAdmin();
            syncTeamMembers();
        } catch (IOException | SQLException exception) {
            throw new IllegalStateException("Could not initialize Celerio database", exception);
        }
    }

    public Optional<UserAccount> authenticate(String login, String password) {
        String sql = """
                SELECT id, name, username, email, password_hash, role, title, active
                FROM users
                WHERE lower(email) = lower(?) OR lower(username) = lower(?)
                """;
        String normalized = login == null ? "" : login.trim();
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalized);
            statement.setString(2, normalized);
            UserAccount authenticatedUser = null;
            try (ResultSet result = statement.executeQuery()) {
                if (result.next() && result.getInt("active") == 1
                        && Passwords.verify(password, result.getString("password_hash"))) {
                    authenticatedUser = readUser(result);
                }
            }
            if (authenticatedUser != null) {
                addActivity(connection, authenticatedUser.id(), authenticatedUser.name() + " signed in");
                return Optional.of(authenticatedUser);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not authenticate user", exception);
        }
        return Optional.empty();
    }

    public UserAccount register(String name, String username, String email, String password) {
        addUser(name, username, email, password, Role.MEMBER, "Team Member", null);
        return authenticate(username, password).orElseThrow();
    }

    public List<UserAccount> users() {
        List<UserAccount> users = new ArrayList<>();
        String sql = "SELECT id, name, username, email, role, title, active FROM users ORDER BY active DESC, name";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                users.add(readUser(result));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load users", exception);
        }
        return users;
    }

    public Optional<UserAccount> userById(int id) {
        String sql = "SELECT id, name, username, email, role, title, active FROM users WHERE id = ?";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(readUser(result));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load user", exception);
        }
        return Optional.empty();
    }

    public List<Project> projects() {
        return projects(false);
    }

    public List<Project> projects(boolean includeArchived) {
        List<Project> projects = new ArrayList<>();
        String sql = """
                SELECT p.id, p.name, p.description, p.manager_id, u.name AS manager_name, p.due_date,
                       p.priority, p.status, p.progress, p.members, p.archived
                FROM projects p
                JOIN users u ON u.id = p.manager_id
                WHERE ? = 1 OR p.archived = 0
                ORDER BY p.archived, COALESCE(p.due_date, '9999-12-31'), p.name
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, includeArchived ? 1 : 0);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    projects.add(readProject(result));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load projects", exception);
        }
        return projects;
    }

    public Optional<Project> projectById(int id) {
        String sql = """
                SELECT p.id, p.name, p.description, p.manager_id, u.name AS manager_name, p.due_date,
                       p.priority, p.status, p.progress, p.members, p.archived
                FROM projects p
                JOIN users u ON u.id = p.manager_id
                WHERE p.id = ?
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(readProject(result));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load project", exception);
        }
        return Optional.empty();
    }

    public List<TaskItem> tasks() {
        List<TaskItem> tasks = new ArrayList<>();
        String sql = """
                SELECT t.id, t.name, t.description, t.project_id, COALESCE(p.name, 'No project') AS project_name,
                       t.assignee_id, COALESCE(u.name, 'Unassigned') AS assignee_name,
                       t.priority, t.status, t.due_date, t.tag
                FROM tasks t
                LEFT JOIN users u ON u.id = t.assignee_id
                LEFT JOIN projects p ON p.id = t.project_id
                ORDER BY COALESCE(t.due_date, '9999-12-31'), t.name
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                tasks.add(readTask(result));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load tasks", exception);
        }
        return tasks;
    }

    public Optional<TaskItem> taskById(int id) {
        String sql = """
                SELECT t.id, t.name, t.description, t.project_id, COALESCE(p.name, 'No project') AS project_name,
                       t.assignee_id, COALESCE(u.name, 'Unassigned') AS assignee_name,
                       t.priority, t.status, t.due_date, t.tag
                FROM tasks t
                LEFT JOIN users u ON u.id = t.assignee_id
                LEFT JOIN projects p ON p.id = t.project_id
                WHERE t.id = ?
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(readTask(result));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load task", exception);
        }
        return Optional.empty();
    }

    public DashboardStats dashboardStats() {
        List<Project> projects = projects();
        List<TaskItem> tasks = tasks();
        int totalProjects = projects.size();
        int completedProjects = (int) projects.stream().filter(project -> project.status().equals("Completed")).count();
        int delayedProjects = (int) projects.stream().filter(project -> project.status().equals("Delayed")).count();
        int ongoingProjects = (int) projects.stream().filter(project -> !project.status().equals("Completed") && !project.status().equals("Delayed")).count();
        int averageProgress = totalProjects == 0 ? 0 : (int) Math.round(projects.stream().mapToInt(Project::progress).average().orElse(0));
        int completedTasks = (int) tasks.stream().filter(task -> task.status().equals("Done")).count();
        int pendingTasks = (int) tasks.stream().filter(task -> task.status().equals("To Do") || task.status().equals("Review")).count();
        int activeTasks = tasks.size() - completedTasks;
        return new DashboardStats(totalProjects, activeTasks, completedTasks, pendingTasks, completedProjects, delayedProjects, ongoingProjects, averageProgress);
    }

    public List<String> activity() {
        List<String> events = new ArrayList<>();
        String sql = "SELECT event, created_at FROM activity ORDER BY id DESC LIMIT 8";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                events.add(result.getString("event") + "||" + result.getString("created_at"));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load activity", exception);
        }
        return events;
    }

    public void addUser(String name, String username, String email, String password, Role role, String title, Integer actorId) {
        validateUniqueUser(null, username, email);
        String sql = "INSERT INTO users(name, username, email, password_hash, role, title, active, created_at) VALUES(?, ?, ?, ?, ?, ?, 1, ?)";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name.trim());
            statement.setString(2, username.trim());
            statement.setString(3, email.trim());
            statement.setString(4, Passwords.hash(password));
            statement.setString(5, role.name());
            statement.setString(6, title.trim());
            statement.setString(7, LocalDateTime.now().toString());
            statement.executeUpdate();
            syncTeamMembers(connection);
            if (actorId != null) {
                addActivity(connection, actorId, "Created user account for " + name.trim());
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not add user", exception);
        }
    }

    public void updateUser(int userId, String name, String username, String email, Role role, String title, boolean active, int actorId) {
        validateUniqueUser(userId, username, email);
        String sql = "UPDATE users SET name = ?, username = ?, email = ?, role = ?, title = ?, active = ? WHERE id = ?";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name.trim());
            statement.setString(2, username.trim());
            statement.setString(3, email.trim());
            statement.setString(4, role.name());
            statement.setString(5, title.trim());
            statement.setInt(6, active ? 1 : 0);
            statement.setInt(7, userId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Updated user account for " + name.trim());
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not update user", exception);
        }
    }

    public void deactivateUser(int userId, int actorId) {
        if (userId == actorId) {
            throw new IllegalStateException("You cannot delete your own signed-in account.");
        }
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement("UPDATE users SET active = 0 WHERE id = ?")) {
            statement.setInt(1, userId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Deactivated a team member");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not delete team member", exception);
        }
    }

    public void updateProfile(int userId, String name, String username, String email, String title) {
        validateUniqueUser(userId, username, email);
        String sql = "UPDATE users SET name = ?, username = ?, email = ?, title = ? WHERE id = ?";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name.trim());
            statement.setString(2, username.trim());
            statement.setString(3, email.trim());
            statement.setString(4, title.trim());
            statement.setInt(5, userId);
            statement.executeUpdate();
            addActivity(connection, userId, "Updated profile");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not update profile", exception);
        }
    }

    public void changePassword(int userId, String currentPassword, String newPassword) {
        String sql = "SELECT password_hash FROM users WHERE id = ?";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next() || !Passwords.verify(currentPassword, result.getString("password_hash"))) {
                    throw new IllegalStateException("Current password is incorrect.");
                }
            }
            try (PreparedStatement update = connection.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
                update.setString(1, Passwords.hash(newPassword));
                update.setInt(2, userId);
                update.executeUpdate();
            }
            addActivity(connection, userId, "Changed password");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not change password", exception);
        }
    }

    public void addProject(String name, String description, int managerId, LocalDate dueDate, String priority, String status, int progress, int members, int actorId) {
        String sql = """
                INSERT INTO projects(name, description, manager_id, due_date, priority, status, progress, members, archived, created_at, updated_at)
                VALUES(?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;
        String now = LocalDateTime.now().toString();
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            writeProject(statement, name, description, managerId, dueDate, priority, status, progress, members);
            statement.setString(9, now);
            statement.setString(10, now);
            statement.executeUpdate();
            addActivity(connection, actorId, "Created project \"" + name.trim() + "\"");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not add project", exception);
        }
    }

    public void updateProject(int projectId, String name, String description, int managerId, LocalDate dueDate, String priority, String status, int progress, int members, int actorId) {
        String sql = """
                UPDATE projects
                SET name = ?, description = ?, manager_id = ?, due_date = ?, priority = ?, status = ?, progress = ?, members = ?, updated_at = ?
                WHERE id = ?
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            writeProject(statement, name, description, managerId, dueDate, priority, status, progress, members);
            statement.setString(9, LocalDateTime.now().toString());
            statement.setInt(10, projectId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Updated project \"" + name.trim() + "\"");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not update project", exception);
        }
    }

    public void archiveProject(int projectId, int actorId) {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement("UPDATE projects SET archived = 1, updated_at = ? WHERE id = ?")) {
            statement.setString(1, LocalDateTime.now().toString());
            statement.setInt(2, projectId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Archived a project");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not archive project", exception);
        }
    }

    public void deleteProject(int projectId, int actorId) {
        try (Connection connection = connect()) {
            try (PreparedStatement tasks = connection.prepareStatement("DELETE FROM tasks WHERE project_id = ?")) {
                tasks.setInt(1, projectId);
                tasks.executeUpdate();
            }
            try (PreparedStatement project = connection.prepareStatement("DELETE FROM projects WHERE id = ?")) {
                project.setInt(1, projectId);
                project.executeUpdate();
            }
            addActivity(connection, actorId, "Deleted a project");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not delete project", exception);
        }
    }

    public void addTask(String name, String description, Integer projectId, Integer assigneeId, String priority, String status, LocalDate dueDate, String tag, int actorId) {
        String sql = """
                INSERT INTO tasks(name, description, project_id, assignee_id, priority, status, due_date, tag, created_by, created_at, updated_at)
                VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        String now = LocalDateTime.now().toString();
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            writeTask(statement, name, description, projectId, assigneeId, priority, status, dueDate, tag);
            statement.setInt(9, actorId);
            statement.setString(10, now);
            statement.setString(11, now);
            statement.executeUpdate();
            addActivity(connection, actorId, "Created task \"" + name.trim() + "\"");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not add task", exception);
        }
    }

    public void updateTask(int taskId, String name, String description, Integer projectId, Integer assigneeId, String priority, String status, LocalDate dueDate, String tag, int actorId) {
        String sql = """
                UPDATE tasks
                SET name = ?, description = ?, project_id = ?, assignee_id = ?, priority = ?, status = ?, due_date = ?, tag = ?, updated_at = ?
                WHERE id = ?
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            writeTask(statement, name, description, projectId, assigneeId, priority, status, dueDate, tag);
            statement.setString(9, LocalDateTime.now().toString());
            statement.setInt(10, taskId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Updated task \"" + name.trim() + "\"");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not update task", exception);
        }
    }

    public void completeTask(int taskId, int actorId) {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement("UPDATE tasks SET status = 'Done', updated_at = ? WHERE id = ?")) {
            statement.setString(1, LocalDateTime.now().toString());
            statement.setInt(2, taskId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Completed a task");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not complete task", exception);
        }
    }

    public void deleteTask(int taskId, int actorId) {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement("DELETE FROM tasks WHERE id = ?")) {
            statement.setInt(1, taskId);
            statement.executeUpdate();
            addActivity(connection, actorId, "Deleted a task");
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not delete task", exception);
        }
    }

    public String setting(String key, String fallback) {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement("SELECT value FROM app_settings WHERE key = ?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString("value") : fallback;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not load setting", exception);
        }
    }

    public void saveSetting(String key, String value) {
        String sql = """
                INSERT INTO app_settings(key, value) VALUES(?, ?)
                ON CONFLICT(key) DO UPDATE SET value = excluded.value
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not save setting", exception);
        }
    }

    public void addActivity(int userId, String event) {
        try (Connection connection = connect()) {
            addActivity(connection, userId, event);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not add activity", exception);
        }
    }

    private void migrate(Statement statement) throws SQLException {
        addColumnIfMissing(statement, "users", "username", "TEXT");
        addColumnIfMissing(statement, "projects", "priority", "TEXT NOT NULL DEFAULT 'Medium'");
        addColumnIfMissing(statement, "projects", "archived", "INTEGER NOT NULL DEFAULT 0");
        addColumnIfMissing(statement, "tasks", "description", "TEXT NOT NULL DEFAULT ''");
        statement.executeUpdate("UPDATE users SET username = lower(replace(name, ' ', '.')) WHERE username IS NULL OR username = ''");
        statement.executeUpdate("UPDATE projects SET priority = 'Medium' WHERE priority IS NULL OR priority = ''");
        statement.executeUpdate("UPDATE projects SET archived = 0 WHERE archived IS NULL");
        statement.executeUpdate("UPDATE tasks SET description = '' WHERE description IS NULL");
        statement.executeUpdate("CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email_unique ON users(lower(email))");
        statement.executeUpdate("CREATE UNIQUE INDEX IF NOT EXISTS idx_users_username_unique ON users(lower(username))");
    }

    private void addColumnIfMissing(Statement statement, String table, String column, String definition) throws SQLException {
        try (ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    return;
                }
            }
        }
        statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    private void ensureBootstrapAdmin() throws SQLException {
        try (Connection connection = connect();
             PreparedStatement findAdmin = connection.prepareStatement("SELECT id, username FROM users WHERE lower(email) = lower(?)")) {
            findAdmin.setString(1, "admin@celerio.local");
            try (ResultSet result = findAdmin.executeQuery()) {
                if (result.next()) {
                    String username = result.getString("username");
                    if (username == null || !username.equalsIgnoreCase("admin")) {
                        try (PreparedStatement update = connection.prepareStatement("UPDATE users SET username = ? WHERE id = ?")) {
                            update.setString(1, "admin");
                            update.setInt(2, result.getInt("id"));
                            update.executeUpdate();
                        }
                    }
                    return;
                }
            }
        }

        try (Connection connection = connect();
             PreparedStatement count = connection.prepareStatement("SELECT COUNT(*) FROM users");
             ResultSet result = count.executeQuery()) {
            if (result.next() && result.getInt(1) > 0) {
                return;
            }
        }

        String sql = "INSERT INTO users(name, username, email, password_hash, role, title, active, created_at) VALUES(?, ?, ?, ?, ?, ?, 1, ?)";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, "Celerio Admin");
            statement.setString(2, "admin");
            statement.setString(3, "admin@celerio.local");
            statement.setString(4, Passwords.hash("admin123"));
            statement.setString(5, Role.ADMIN.name());
            statement.setString(6, "Workspace Administrator");
            statement.setString(7, LocalDateTime.now().toString());
            statement.executeUpdate();
        }
    }

    private void syncTeamMembers() throws SQLException {
        try (Connection connection = connect()) {
            syncTeamMembers(connection);
        }
    }

    private void syncTeamMembers(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT OR IGNORE INTO team_members(user_id, created_at)
                    SELECT id, created_at FROM users
                    """);
        }
    }

    private void validateUniqueUser(Integer userId, String username, String email) {
        String sql = """
                SELECT id, username, email FROM users
                WHERE (lower(username) = lower(?) OR lower(email) = lower(?))
                  AND (? IS NULL OR id != ?)
                """;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username.trim());
            statement.setString(2, email.trim());
            statement.setObject(3, userId);
            statement.setObject(4, userId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    if (result.getString("username").equalsIgnoreCase(username.trim())) {
                        throw new IllegalStateException("Username is already taken.");
                    }
                    throw new IllegalStateException("Email is already registered.");
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not validate user uniqueness", exception);
        }
    }

    private void addActivity(Connection connection, int userId, String event) throws SQLException {
        String sql = "INSERT INTO activity(user_id, event, created_at) VALUES(?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, event);
            statement.setString(3, LocalDateTime.now().toString());
            statement.executeUpdate();
        }
    }

    private Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(DB_URL);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA journal_mode = WAL");
        }
        return connection;
    }

    private Project readProject(ResultSet result) throws SQLException {
        return new Project(
                result.getInt("id"),
                result.getString("name"),
                result.getString("description"),
                result.getInt("manager_id"),
                result.getString("manager_name"),
                readDate(result.getString("due_date")),
                result.getString("priority"),
                result.getString("status"),
                result.getInt("progress"),
                result.getInt("members"),
                result.getInt("archived") == 1
        );
    }

    private TaskItem readTask(ResultSet result) throws SQLException {
        int projectId = result.getInt("project_id");
        boolean projectWasNull = result.wasNull();
        int assigneeId = result.getInt("assignee_id");
        boolean assigneeWasNull = result.wasNull();
        return new TaskItem(
                result.getInt("id"),
                result.getString("name"),
                result.getString("description"),
                projectWasNull ? null : projectId,
                result.getString("project_name"),
                assigneeWasNull ? null : assigneeId,
                result.getString("assignee_name"),
                result.getString("priority"),
                result.getString("status"),
                readDate(result.getString("due_date")),
                result.getString("tag")
        );
    }

    private UserAccount readUser(ResultSet result) throws SQLException {
        return new UserAccount(
                result.getInt("id"),
                result.getString("name"),
                result.getString("username"),
                result.getString("email"),
                Role.valueOf(result.getString("role")),
                result.getString("title"),
                result.getInt("active") == 1
        );
    }

    private void writeProject(PreparedStatement statement, String name, String description, int managerId, LocalDate dueDate, String priority, String status, int progress, int members) throws SQLException {
        statement.setString(1, name.trim());
        statement.setString(2, description.trim());
        statement.setInt(3, managerId);
        statement.setString(4, dueDate == null ? null : dueDate.toString());
        statement.setString(5, priority);
        statement.setString(6, status);
        statement.setInt(7, progress);
        statement.setInt(8, members);
    }

    private void writeTask(PreparedStatement statement, String name, String description, Integer projectId, Integer assigneeId, String priority, String status, LocalDate dueDate, String tag) throws SQLException {
        statement.setString(1, name.trim());
        statement.setString(2, description.trim());
        setNullableInt(statement, 3, projectId);
        setNullableInt(statement, 4, assigneeId);
        statement.setString(5, priority);
        statement.setString(6, status);
        statement.setString(7, dueDate == null ? null : dueDate.toString());
        statement.setString(8, tag.trim());
    }

    private LocalDate readDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }

    private void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setObject(index, null);
        } else {
            statement.setInt(index, value);
        }
    }
}
