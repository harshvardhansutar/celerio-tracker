package com.celerio;

import com.celerio.data.AppRepository;
import com.celerio.model.DashboardStats;
import com.celerio.model.Project;
import com.celerio.model.Role;
import com.celerio.model.Session;
import com.celerio.model.TaskItem;
import com.celerio.model.UserAccount;
import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.chart.LineChart;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressBar;
import javafx.css.PseudoClass;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Control;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.geometry.Rectangle2D;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

public class CelerioApp extends Application {
    private static final double DEFAULT_WIDTH = 1440;
    private static final double DEFAULT_HEIGHT = 900;
    private static final double MIN_WIDTH = 1100;
    private static final double MIN_HEIGHT = 720;

    private final AppRepository repository = new AppRepository();
    private final StackPane appHost = new StackPane();
    private final StackPane pageHost = new StackPane();
    private final Map<String, Button> navButtons = new HashMap<>();
    private final Preferences preferences = Preferences.userNodeForPackage(CelerioApp.class);

    private Stage stage;
    private Session session;
    private TextField globalSearch;
    private String projectStatusFilter = "All";
    private String projectPriorityFilter = "All";
    private String taskPriorityFilter = "All";
    private String taskStatusFilter = "All";
    private String taskProjectFilter = "All";
    private String taskUserFilter = "All";
    private String teamRoleFilter = "All";
    private boolean darkMode;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        repository.initialize();
        darkMode = Boolean.parseBoolean(repository.setting("darkMode", preferences.getBoolean("darkMode", false) ? "true" : "false"));
        applyTheme();

        Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
        double availableWidth = Math.max(900, bounds.getWidth() - 64);
        double availableHeight = Math.max(620, bounds.getHeight() - 64);
        double minWidth = Math.min(MIN_WIDTH, availableWidth);
        double minHeight = Math.min(MIN_HEIGHT, availableHeight);
        double width = clamp(DEFAULT_WIDTH, minWidth, availableWidth);
        double height = clamp(DEFAULT_HEIGHT, minHeight, availableHeight);

        Scene scene = new Scene(appHost, width, height);
        scene.getStylesheets().add(getClass().getResource("/com/celerio/styles.css").toExternalForm());
        stage.setTitle("Celerio - Team Project & Task Management Platform");
        stage.setMinWidth(minWidth);
        stage.setMinHeight(minHeight);
        stage.setScene(scene);
        stage.setWidth(width);
        stage.setHeight(height);
        stage.setOnShown(event -> stage.centerOnScreen());
        showLogin();
        stage.show();
    }

    private void showLogin() {
        VBox shell = new VBox(24);
        shell.getStyleClass().add("login-shell");
        shell.setAlignment(Pos.CENTER);

        VBox card = new VBox(18);
        card.getStyleClass().add("login-card");
        card.setMaxWidth(460);

        HBox logo = new HBox(14);
        logo.setAlignment(Pos.CENTER_LEFT);
        Label mark = new Label("C");
        mark.getStyleClass().add("logo-mark");
        Label wordmark = new Label("CELERIO");
        wordmark.getStyleClass().add("login-wordmark");
        logo.getChildren().addAll(mark, wordmark);

        Label title = new Label("Sign in to your workspace");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Use your username or email. Bootstrap admin: admin or admin@celerio.local / admin123.");
        subtitle.getStyleClass().add("login-subtitle");
        subtitle.setWrapText(true);

        TextField login = new TextField(preferences.get("rememberedLogin", "admin"));
        login.setPromptText("Username or email");
        login.getStyleClass().add("search-field");
        PasswordField password = new PasswordField();
        password.setPromptText("Password");
        password.getStyleClass().add("search-field");
        CheckBox remember = new CheckBox("Remember me");
        remember.getStyleClass().add("check-control");
        remember.setSelected(preferences.getBoolean("rememberMe", true));

        Label error = new Label();
        error.getStyleClass().add("error-text");

        Button signIn = primaryButton("Sign In");
        signIn.setMaxWidth(Double.MAX_VALUE);
        signIn.setOnAction(event -> {
            if (login.getText().isBlank() || password.getText().isBlank()) {
                error.setText("Username/email and password are required.");
                return;
            }
            Optional<UserAccount> user = repository.authenticate(login.getText(), password.getText());
            if (user.isPresent()) {
                preferences.putBoolean("rememberMe", remember.isSelected());
                if (remember.isSelected()) {
                    preferences.put("rememberedLogin", login.getText().trim());
                } else {
                    preferences.remove("rememberedLogin");
                }
                session = new Session(user.get());
                showWorkspace();
            } else {
                error.setText("Invalid credentials or inactive account.");
            }
        });

        Button register = filterButton("Create Account");
        register.setMaxWidth(Double.MAX_VALUE);
        register.setOnAction(event -> showRegister());

        card.getChildren().addAll(logo, title, subtitle, login, password, remember, signIn, register, error);
        shell.getChildren().add(card);
        appHost.getChildren().setAll(shell);
    }

    private void showWorkspace() {
        navButtons.clear();
        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        root.setLeft(createSidebar());

        VBox workspace = new VBox(24);
        workspace.getStyleClass().add("workspace");
        workspace.getChildren().addAll(createTopBar(), pageHost);
        VBox.setVgrow(pageHost, Priority.ALWAYS);
        root.setCenter(workspace);

        appHost.getChildren().setAll(root);
        showPage("Dashboard");
    }

    private VBox createSidebar() {
        VBox sidebar = new VBox(28);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(280);

        HBox logo = new HBox(14);
        logo.setAlignment(Pos.CENTER_LEFT);
        Label mark = new Label("C");
        mark.getStyleClass().add("logo-mark");
        Label wordmark = new Label("CELERIO");
        wordmark.getStyleClass().add("wordmark");
        logo.getChildren().addAll(mark, wordmark);

        VBox nav = new VBox(8);
        List<String> items = List.of("Dashboard", "Projects", "Tasks", "Calendar", "Team", "Reports", "Notifications", "Settings", "Logout");
        for (String item : items) {
            Button button = new Button(itemIcon(item) + "  " + item);
            button.getStyleClass().add("nav-item");
            button.setMaxWidth(Double.MAX_VALUE);
            button.setAlignment(Pos.CENTER_LEFT);
            button.setOnAction(event -> {
                if (item.equals("Logout")) {
                    session = null;
                    showLogin();
                } else {
                    showPage(item);
                }
            });
            navButtons.put(item, button);
            nav.getChildren().add(button);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        VBox plan = new VBox(10);
        plan.getStyleClass().add("sidebar-plan");
        Label planTitle = new Label(session.user().role().label() + " Access");
        planTitle.getStyleClass().add("plan-title");
        Label planCopy = new Label(roleDescription(session.user().role()));
        planCopy.getStyleClass().add("plan-copy");
        planCopy.setWrapText(true);
        plan.getChildren().addAll(planTitle, planCopy);

        sidebar.getChildren().addAll(logo, nav, spacer, plan);
        return sidebar;
    }

    private HBox createTopBar() {
        HBox topBar = new HBox(18);
        topBar.getStyleClass().add("topbar");
        topBar.setAlignment(Pos.CENTER_LEFT);

        globalSearch = new TextField();
        globalSearch.setPromptText("Search projects, tasks, users...");
        globalSearch.getStyleClass().add("search-field");
        globalSearch.textProperty().addListener((observable, oldValue, newValue) -> showPage(activePage()));
        HBox.setHgrow(globalSearch, Priority.ALWAYS);

        Button bell = new Button("!");
        bell.getStyleClass().add("icon-button");
        bell.setOnAction(event -> showPage("Notifications"));

        HBox profile = new HBox(12);
        profile.getStyleClass().add("profile-chip");
        profile.setAlignment(Pos.CENTER_LEFT);
        Label avatar = avatar(session.user().initials());
        VBox identity = new VBox(2);
        Label name = new Label(session.user().name());
        name.getStyleClass().add("profile-name");
        Label role = new Label(session.user().role().label() + " / " + session.user().title());
        role.getStyleClass().add("profile-role");
        identity.getChildren().addAll(name, role);
        Label arrow = new Label("v");
        arrow.getStyleClass().add("dropdown-arrow");
        profile.getChildren().addAll(avatar, identity, arrow);

        topBar.getChildren().addAll(globalSearch, bell, profile);
        return topBar;
    }

    private String activePage() {
        return navButtons.entrySet().stream()
                .filter(entry -> entry.getValue().getStyleClass().contains("active"))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse("Dashboard");
    }

    private void showPage(String name) {
        navButtons.values().forEach(button -> button.getStyleClass().remove("active"));
        Button active = navButtons.get(name);
        if (active != null) {
            active.getStyleClass().add("active");
        }

        pageHost.getChildren().setAll(switch (name) {
            case "Projects" -> scrollable(projectsPage());
            case "Tasks" -> scrollable(tasksPage());
            case "Team" -> scrollable(teamPage());
            case "Reports" -> scrollable(reportsPage());
            case "Calendar" -> scrollable(placeholderPage("Calendar", "Connect real milestones and sprint dates from your project records."));
            case "Notifications" -> scrollable(notificationsPage());
            case "Settings" -> scrollable(settingsPage());
            default -> scrollable(dashboardPage());
        });
    }

    private ScrollPane scrollable(VBox content) {
        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.getStyleClass().add("page-scroll");
        scrollPane.setFitToWidth(true);
        return scrollPane;
    }

    private VBox dashboardPage() {
        DashboardStats stats = repository.dashboardStats();
        VBox page = page("Dashboard", "Track team execution, project risk, and operational throughput.");

        HBox statCards = new HBox(18);
        statCards.getChildren().addAll(
                statCard("Total Projects", String.valueOf(stats.totalProjects()), liveLabel(stats.totalProjects(), "project"), "P"),
                statCard("Active Tasks", String.valueOf(stats.activeTasks()), liveLabel(stats.activeTasks(), "active task"), "T"),
                statCard("Completed Tasks", String.valueOf(stats.completedTasks()), liveLabel(stats.completedTasks(), "completed task"), "C"),
                statCard("Pending Tasks", String.valueOf(stats.pendingTasks()), liveLabel(stats.pendingTasks(), "pending task"), "Q")
        );

        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(18);
        ColumnConstraints wide = new ColumnConstraints();
        wide.setPercentWidth(64);
        ColumnConstraints narrow = new ColumnConstraints();
        narrow.setPercentWidth(36);
        grid.getColumnConstraints().addAll(wide, narrow);
        grid.add(projectSummaryCard(), 0, 0);
        grid.add(progressWidget(stats), 1, 0);
        grid.add(activityFeed(), 0, 1);
        grid.add(workloadAnalytics(), 1, 1);

        page.getChildren().addAll(statCards, grid);
        return page;
    }

    private VBox projectsPage() {
        VBox page = page("Projects", "Plan, prioritize, and monitor every initiative across the team.");
        List<Project> projects = filteredProjects(repository.projects());

        HBox toolbar = new HBox(12);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        Button create = primaryButton("+ Create Project");
        create.setDisable(!session.role().canManageProjects());
        create.setOnAction(event -> showProjectDialog());
        ComboBox<String> statusFilter = combo(List.of("All", "Planning", "Active", "In Progress", "Testing", "Completed"), projectStatusFilter);
        statusFilter.valueProperty().addListener((observable, oldValue, newValue) -> {
            projectStatusFilter = newValue;
            showPage("Projects");
        });
        ComboBox<String> priorityFilter = combo(List.of("All", "Low", "Medium", "High", "Critical"), projectPriorityFilter);
        priorityFilter.valueProperty().addListener((observable, oldValue, newValue) -> {
            projectPriorityFilter = newValue;
            showPage("Projects");
        });
        toolbar.getChildren().addAll(create, labelled("Status", statusFilter), labelled("Priority", priorityFilter));

        GridPane cards = new GridPane();
        cards.setHgap(18);
        cards.setVgap(18);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(33.33);
            cards.getColumnConstraints().add(column);
        }

        if (projects.isEmpty()) {
            page.getChildren().addAll(toolbar, emptyCard("No projects yet", "Create a project to start tracking real delivery work."));
            return page;
        }

        for (int i = 0; i < projects.size(); i++) {
            cards.add(projectCard(projects.get(i)), i % 3, i / 3);
        }

        page.getChildren().addAll(toolbar, cards);
        return page;
    }

    private VBox tasksPage() {
        VBox page = page("Tasks", "Review assignments, unblock work, and move execution through the pipeline.");
        List<TaskItem> tasks = filteredTasks(repository.tasks());

        HBox filters = new HBox(12);
        filters.setAlignment(Pos.CENTER_LEFT);
        Button create = primaryButton("+ Create Task");
        create.setDisable(!session.role().canManageTasks());
        create.setOnAction(event -> showTaskDialog());
        ComboBox<String> priority = combo(List.of("All", "Low", "Medium", "High", "Critical"), taskPriorityFilter);
        priority.valueProperty().addListener((observable, oldValue, newValue) -> {
            taskPriorityFilter = newValue;
            showPage("Tasks");
        });
        ComboBox<String> status = combo(List.of("All", "To Do", "In Progress", "Review", "Done"), taskStatusFilter);
        status.valueProperty().addListener((observable, oldValue, newValue) -> {
            taskStatusFilter = newValue;
            showPage("Tasks");
        });
        ComboBox<String> project = combo(projectFilterOptions(), taskProjectFilter);
        project.valueProperty().addListener((observable, oldValue, newValue) -> {
            taskProjectFilter = newValue;
            showPage("Tasks");
        });
        ComboBox<String> user = combo(userFilterOptions(), taskUserFilter);
        user.valueProperty().addListener((observable, oldValue, newValue) -> {
            taskUserFilter = newValue;
            showPage("Tasks");
        });
        filters.getChildren().addAll(create, labelled("Priority", priority), labelled("Status", status), labelled("Project", project), labelled("User", user));

        VBox tableCard = card();
        TableView<TaskItem> table = taskTable(tasks);
        HBox tableActions = new HBox(8);
        Button edit = filterButton("Edit Selected");
        edit.setDisable(!session.role().canManageTasks());
        edit.setOnAction(event -> {
            TaskItem selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) {
                showError("Select a task first.");
                return;
            }
            showTaskDialog(selected);
        });
        Button complete = filterButton("Complete");
        complete.setDisable(!session.role().canManageTasks());
        complete.setOnAction(event -> {
            TaskItem selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) {
                showError("Select a task first.");
                return;
            }
            repository.completeTask(selected.id(), session.user().id());
            showPage("Tasks");
        });
        Button delete = filterButton("Delete");
        delete.setDisable(!session.role().canManageTasks());
        delete.setOnAction(event -> {
            TaskItem selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) {
                showError("Select a task first.");
                return;
            }
            confirm("Delete task?", "This removes the selected task permanently.", () -> {
                repository.deleteTask(selected.id(), session.user().id());
                showPage("Tasks");
            });
        });
        tableActions.getChildren().addAll(edit, complete, delete);
        tableCard.getChildren().addAll(sectionHeader("Task Management", liveLabel(tasks.size(), "visible task")), tableActions, table);

        HBox kanban = new HBox(16);
        for (String statusName : List.of("To Do", "In Progress", "Review", "Done")) {
            List<TaskItem> statusTasks = tasks.stream().filter(task -> task.status().equals(statusName)).toList();
            kanban.getChildren().add(kanbanColumn(statusName, statusTasks));
        }

        page.getChildren().addAll(filters, tableCard, kanban);
        return page;
    }

    private VBox teamPage() {
        VBox page = page("Team", "Manage ownership, utilization, and role-based access.");
        List<UserAccount> users = filteredUsers(repository.users());

        HBox actions = new HBox(12);
        actions.setAlignment(Pos.CENTER_LEFT);
        Button add = primaryButton("+ Add Member");
        add.setDisable(!session.role().canManageUsers());
        add.setOnAction(event -> showUserDialog());
        ComboBox<String> roleFilter = combo(List.of("All", "Admin", "Project Manager", "Team Member", "Viewer"), teamRoleFilter);
        roleFilter.valueProperty().addListener((observable, oldValue, newValue) -> {
            teamRoleFilter = newValue;
            showPage("Team");
        });
        actions.getChildren().addAll(add, labelled("Role", roleFilter));

        GridPane members = new GridPane();
        members.setHgap(18);
        members.setVgap(18);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(33.33);
            members.getColumnConstraints().add(column);
        }

        for (int i = 0; i < users.size(); i++) {
            members.add(memberCard(users.get(i)), i % 3, i / 3);
        }

        page.getChildren().addAll(actions, users.isEmpty() ? emptyCard("No matching members", "Try a different search term.") : members);
        return page;
    }

    private VBox reportsPage() {
        VBox page = page("Reports", "Understand completion trends, progress, productivity, and workload balance.");

        GridPane charts = new GridPane();
        charts.setHgap(18);
        charts.setVgap(18);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setPercentWidth(50);
        charts.getColumnConstraints().addAll(c1, c2);

        charts.add(taskCompletionLineCard(), 0, 0);
        charts.add(progressBreakdownCard(), 1, 0);
        charts.add(productivityBarCard(), 0, 1);
        charts.add(workloadPieCard(), 1, 1);
        page.getChildren().add(charts);
        return page;
    }

    private VBox notificationsPage() {
        VBox page = page("Notifications", "Recent workspace events from real app activity.");
        page.getChildren().add(activityFeed());
        return page;
    }

    private VBox settingsPage() {
        VBox page = page("Settings", "Profile, password, theme, and application preferences.");
        VBox account = card();
        Button editProfile = primaryButton("Edit Profile");
        editProfile.setOnAction(event -> showProfileDialog());
        Button changePassword = filterButton("Change Password");
        changePassword.setOnAction(event -> showChangePasswordDialog());
        account.getChildren().addAll(
                sectionHeader("Signed In User", "Authenticated local session"),
                detailRow("Name", session.user().name()),
                detailRow("Username", session.user().username()),
                detailRow("Email", session.user().email()),
                detailRow("Role", session.user().role().label()),
                detailRow("Database", "data/celerio.db"),
                new HBox(8, editProfile, changePassword)
        );

        VBox preferencesCard = card();
        CheckBox theme = new CheckBox("Dark Mode");
        theme.getStyleClass().add("check-control");
        theme.setSelected(darkMode);
        theme.selectedProperty().addListener((observable, oldValue, newValue) -> {
            darkMode = newValue;
            preferences.putBoolean("darkMode", newValue);
            repository.saveSetting("darkMode", String.valueOf(newValue));
            applyTheme();
        });
        CheckBox notifications = new CheckBox("Notifications");
        notifications.getStyleClass().add("check-control");
        notifications.setSelected(Boolean.parseBoolean(repository.setting("notifications", "true")));
        notifications.selectedProperty().addListener((observable, oldValue, newValue) -> repository.saveSetting("notifications", String.valueOf(newValue)));
        CheckBox refresh = new CheckBox("Auto Refresh");
        refresh.getStyleClass().add("check-control");
        refresh.setSelected(Boolean.parseBoolean(repository.setting("autoRefresh", "false")));
        refresh.selectedProperty().addListener((observable, oldValue, newValue) -> repository.saveSetting("autoRefresh", String.valueOf(newValue)));
        preferencesCard.getChildren().addAll(sectionHeader("Application Settings", "Saved in the local database"), theme, notifications, refresh);
        page.getChildren().addAll(account, preferencesCard);
        return page;
    }

    private VBox placeholderPage(String title, String subtitle) {
        VBox page = page(title, subtitle);
        page.getChildren().add(emptyCard(title, subtitle));
        return page;
    }

    private VBox page(String title, String subtitle) {
        VBox page = new VBox(22);
        page.getStyleClass().add("page");
        VBox copy = new VBox(6);
        Label h1 = new Label(title);
        h1.getStyleClass().add("page-title");
        Label sub = new Label(subtitle);
        sub.getStyleClass().add("page-subtitle");
        copy.getChildren().addAll(h1, sub);
        page.getChildren().add(copy);
        return page;
    }

    private VBox projectSummaryCard() {
        VBox card = card();
        List<Project> projects = filteredProjects(repository.projects());
        card.getChildren().add(sectionHeader("Project Summary", liveLabel(projects.size(), "visible project")));
        if (projects.isEmpty()) {
            card.getChildren().add(emptyContent("No projects match the current workspace view."));
            return card;
        }

        GridPane table = new GridPane();
        table.getStyleClass().add("data-table");
        String[] headers = {"Project Name", "Project Manager", "Due Date", "Status", "Progress", "Members"};
        for (int i = 0; i < headers.length; i++) {
            Label header = new Label(headers[i]);
            header.getStyleClass().add("table-header");
            table.add(header, i, 0);
        }

        int row = 1;
        for (Project project : projects.stream().limit(6).toList()) {
            addCell(table, project.name(), 0, row, null);
            addCell(table, project.managerName(), 1, row, null);
            addCell(table, formatDate(project.dueDate()), 2, row, null);
            addCell(table, project.status(), 3, row, badgeClass(project.status()));
            addCell(table, project.progress() + "%", 4, row, null);
            addCell(table, String.valueOf(project.members()), 5, row, null);
            row++;
        }

        for (int i = 0; i < headers.length; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(i == 0 ? 28 : 14.4);
            table.getColumnConstraints().add(cc);
        }
        card.getChildren().add(table);
        return card;
    }

    private VBox progressWidget(DashboardStats stats) {
        VBox card = card();
        card.setAlignment(Pos.CENTER);
        card.getChildren().add(sectionHeader("Overall Progress", "Workspace delivery health"));

        double value = stats.averageProgress() / 100.0;
        ProgressIndicator progress = new ProgressIndicator(value);
        progress.getStyleClass().add("progress-ring");
        progress.setPrefSize(180, 180);

        StackPane ring = new StackPane(progress);
        Label percent = new Label(stats.averageProgress() + "%");
        percent.getStyleClass().add("progress-percent");
        Label done = new Label("Average Progress");
        done.getStyleClass().add("progress-caption");
        VBox ringText = new VBox(2, percent, done);
        ringText.setAlignment(Pos.CENTER);
        ring.getChildren().add(ringText);

        GridPane metrics = new GridPane();
        metrics.getStyleClass().add("metric-grid");
        metrics.setHgap(12);
        metrics.setVgap(12);
        metrics.add(metric(String.valueOf(stats.totalProjects()), "Total Projects"), 0, 0);
        metrics.add(metric(String.valueOf(stats.completedProjects()), "Completed"), 1, 0);
        metrics.add(metric(String.valueOf(stats.delayedProjects()), "Delayed"), 0, 1);
        metrics.add(metric(String.valueOf(stats.ongoingProjects()), "On Going"), 1, 1);

        card.getChildren().addAll(ring, metrics);
        return card;
    }

    private VBox activityFeed() {
        VBox card = card();
        List<String> events = repository.activity();
        card.getChildren().add(sectionHeader("Activity Feed", "Recent changes and collaboration updates"));
        if (events.isEmpty()) {
            card.getChildren().add(emptyContent("No activity yet. Create a user, project, or task to populate this feed."));
            return card;
        }
        events.forEach(event -> {
            String[] parts = event.split("\\|\\|", 2);
            card.getChildren().add(activity(parts[0], parts.length > 1 ? parts[1] : ""));
        });
        return card;
    }

    private VBox workloadAnalytics() {
        VBox card = card();
        List<TaskItem> tasks = repository.tasks();
        card.getChildren().add(sectionHeader("Workload Analytics", "Assigned task volume by team member"));
        if (tasks.isEmpty()) {
            card.getChildren().add(emptyContent("No task workload available yet."));
            return card;
        }

        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.getStyleClass().add("clean-chart");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setMaxHeight(240);

        Map<String, Long> counts = tasks.stream().collect(Collectors.groupingBy(TaskItem::assigneeName, Collectors.counting()));
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        counts.forEach((name, count) -> series.getData().add(new XYChart.Data<>(shortName(name), count)));
        chart.getData().add(series);
        card.getChildren().add(chart);
        return card;
    }

    private VBox projectCard(Project project) {
        VBox card = card();
        Label title = new Label(project.name());
        title.getStyleClass().add("project-title");
        Label desc = new Label(project.description().isBlank() ? "No description added." : project.description());
        desc.getStyleClass().add("project-description");
        desc.setWrapText(true);
        ProgressBar bar = new ProgressBar(project.progress() / 100.0);
        bar.getStyleClass().add("project-progress");
        bar.setMaxWidth(Double.MAX_VALUE);
        HBox meta = new HBox(12);
        meta.setAlignment(Pos.CENTER_LEFT);
        Label deadline = new Label("Due " + formatDate(project.dueDate()));
        deadline.getStyleClass().add("muted-text");
        Label status = new Label(project.status());
        status.getStyleClass().addAll("badge", badgeClass(project.status()));
        Label priority = new Label(project.priority());
        priority.getStyleClass().addAll("badge", priorityClass(project.priority()));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        meta.getChildren().addAll(deadline, spacer, priority, status, avatar(project.managerName().substring(0, 1).toUpperCase()));
        HBox actions = new HBox(8);
        Button details = filterButton("Details");
        details.setOnAction(event -> showProjectDetails(project));
        Button edit = filterButton("Edit");
        edit.setDisable(!session.role().canManageProjects());
        edit.setOnAction(event -> showProjectDialog(project));
        Button archive = filterButton("Archive");
        archive.setDisable(!session.role().canManageProjects());
        archive.setOnAction(event -> confirm("Archive project?", "Archived projects leave active dashboards.", () -> {
            repository.archiveProject(project.id(), session.user().id());
            showPage("Projects");
        }));
        Button delete = filterButton("Delete");
        delete.setDisable(!session.role().canManageProjects());
        delete.setOnAction(event -> confirm("Delete project?", "This also deletes tasks linked to the project.", () -> {
            repository.deleteProject(project.id(), session.user().id());
            showPage("Projects");
        }));
        actions.getChildren().addAll(details, edit, archive, delete);
        card.getChildren().addAll(title, desc, bar, meta, actions);
        return card;
    }

    private TableView<TaskItem> taskTable(List<TaskItem> tasks) {
        TableView<TaskItem> table = new TableView<>();
        table.getStyleClass().add("task-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPrefHeight(280);
        table.setPlaceholder(emptyContent("No tasks found."));

        table.getColumns().addAll(
                column("Task Name", TaskItem::name),
                column("Assigned To", TaskItem::assigneeName),
                column("Project", TaskItem::projectName),
                column("Priority", TaskItem::priority),
                column("Status", TaskItem::status),
                column("Due Date", task -> formatDate(task.dueDate()))
        );
        table.setItems(FXCollections.observableArrayList(tasks));
        return table;
    }

    private TableColumn<TaskItem, String> column(String title, java.util.function.Function<TaskItem, String> getter) {
        TableColumn<TaskItem, String> column = new TableColumn<>(title);
        column.setCellValueFactory(data -> new SimpleStringProperty(getter.apply(data.getValue())));
        return column;
    }

    private VBox kanbanColumn(String title, List<TaskItem> tasks) {
        VBox column = new VBox(12);
        column.getStyleClass().add("kanban-column");
        HBox.setHgrow(column, Priority.ALWAYS);
        Label heading = new Label(title + "  " + tasks.size());
        heading.getStyleClass().add("kanban-title");
        column.getChildren().add(heading);
        if (tasks.isEmpty()) {
            column.getChildren().add(emptyContent("No tasks"));
            return column;
        }
        tasks.forEach(task -> column.getChildren().add(taskCard(task)));
        return column;
    }

    private VBox taskCard(TaskItem task) {
        VBox card = new VBox(10);
        card.getStyleClass().add("task-card");
        Label name = new Label(task.name());
        name.getStyleClass().add("task-title");
        Label description = new Label(task.description().isBlank() ? task.projectName() : task.description());
        description.getStyleClass().add("muted-text");
        description.setWrapText(true);
        Label tag = new Label(task.tag().isBlank() ? task.priority() : task.tag());
        tag.getStyleClass().addAll("badge", priorityClass(task.priority()));
        HBox footer = new HBox(8);
        footer.setAlignment(Pos.CENTER_LEFT);
        Label due = new Label(formatDate(task.dueDate()));
        due.getStyleClass().add("muted-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        footer.getChildren().addAll(due, spacer, avatar(task.assigneeName().substring(0, 1).toUpperCase()));
        HBox actions = new HBox(8);
        Button edit = filterButton("Edit");
        edit.setDisable(!session.role().canManageTasks());
        edit.setOnAction(event -> showTaskDialog(task));
        Button done = filterButton("Done");
        done.setDisable(!session.role().canManageTasks() || task.status().equals("Done"));
        done.setOnAction(event -> {
            repository.completeTask(task.id(), session.user().id());
            showPage("Tasks");
        });
        actions.getChildren().addAll(edit, done);
        card.getChildren().addAll(name, description, tag, footer, actions);
        return card;
    }

    private VBox memberCard(UserAccount user) {
        VBox card = card();
        HBox head = new HBox(12);
        head.setAlignment(Pos.CENTER_LEFT);
        VBox identity = new VBox(4);
        Label name = new Label(user.name());
        name.getStyleClass().add("project-title");
        Label role = new Label(user.title().isBlank() ? user.role().label() : user.title());
        role.getStyleClass().add("muted-text");
        identity.getChildren().addAll(name, role);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label badge = new Label(user.role().label());
        badge.getStyleClass().addAll("badge", roleClass(user.role()));
        head.getChildren().addAll(avatar(user.initials()), identity, spacer, badge);

        long assignedTasks = repository.tasks().stream().filter(task -> task.assigneeName().equals(user.name())).count();
        long managedProjects = repository.projects().stream().filter(project -> project.managerName().equals(user.name())).count();
        GridPane stats = new GridPane();
        stats.setHgap(12);
        stats.setVgap(12);
        stats.add(metric(String.valueOf(managedProjects), "Projects"), 0, 0);
        stats.add(metric(String.valueOf(assignedTasks), "Tasks"), 1, 0);
        stats.add(metric(user.active() ? "Active" : "Inactive", "Account"), 0, 1, 2, 1);
        HBox actions = new HBox(8);
        Button edit = filterButton("Edit");
        edit.setDisable(!session.role().canManageUsers());
        edit.setOnAction(event -> showUserDialog(user));
        Button delete = filterButton("Delete");
        delete.setDisable(!session.role().canManageUsers() || user.id() == session.user().id());
        delete.setOnAction(event -> confirm("Delete member?", "The account will be deactivated and hidden from active work.", () -> {
            repository.deactivateUser(user.id(), session.user().id());
            showPage("Team");
        }));
        actions.getChildren().addAll(edit, delete);
        card.getChildren().addAll(head, stats, detailRow("Username", user.username()), detailRow("Email", user.email()), actions);
        return card;
    }

    private VBox taskCompletionLineCard() {
        VBox card = card();
        List<TaskItem> tasks = repository.tasks();
        card.getChildren().add(sectionHeader("Task Completion Report", "Task status flow across the pipeline"));
        if (tasks.isEmpty()) {
            card.getChildren().add(emptyContent("No task trend data yet."));
            return card;
        }
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        LineChart<String, Number> chart = new LineChart<>(x, y);
        chart.getStyleClass().add("clean-chart");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(280);
        Map<String, Long> counts = tasks.stream().collect(Collectors.groupingBy(TaskItem::status, Collectors.counting()));
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        List.of("To Do", "In Progress", "Review", "Done").forEach(status -> series.getData().add(new XYChart.Data<>(status, counts.getOrDefault(status, 0L))));
        chart.getData().add(series);
        card.getChildren().add(chart);
        return card;
    }

    private VBox progressBreakdownCard() {
        VBox card = card();
        List<Project> projects = repository.projects();
        card.getChildren().add(sectionHeader("Project Progress", "Portfolio mix"));
        if (projects.isEmpty()) {
            card.getChildren().add(emptyContent("No project progress data yet."));
            return card;
        }
        Map<String, Long> counts = projects.stream().collect(Collectors.groupingBy(Project::status, Collectors.counting()));
        int total = projects.size();
        card.getChildren().addAll(
                progressRow("Completed", counts.getOrDefault("Completed", 0L) / (double) total, "completed-fill"),
                progressRow("Active", counts.getOrDefault("Active", 0L) / (double) total, "active-fill"),
                progressRow("In Progress", counts.getOrDefault("In Progress", 0L) / (double) total, "progress-fill"),
                progressRow("Delayed", counts.getOrDefault("Delayed", 0L) / (double) total, "delayed-fill")
        );
        return card;
    }

    private VBox productivityBarCard() {
        VBox card = card();
        List<TaskItem> tasks = repository.tasks().stream().filter(task -> task.status().equals("Done")).toList();
        card.getChildren().add(sectionHeader("Team Productivity", "Completed tasks by assignee"));
        if (tasks.isEmpty()) {
            card.getChildren().add(emptyContent("No completed tasks yet."));
            return card;
        }
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.getStyleClass().add("clean-chart");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(280);
        Map<String, Long> counts = tasks.stream().collect(Collectors.groupingBy(TaskItem::assigneeName, Collectors.counting()));
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        counts.forEach((name, count) -> series.getData().add(new XYChart.Data<>(shortName(name), count)));
        chart.getData().add(series);
        card.getChildren().add(chart);
        return card;
    }

    private VBox workloadPieCard() {
        VBox card = card();
        List<TaskItem> tasks = repository.tasks();
        card.getChildren().add(sectionHeader("Workload Distribution", "Task priority mix"));
        if (tasks.isEmpty()) {
            card.getChildren().add(emptyContent("No workload distribution yet."));
            return card;
        }
        Map<String, Long> counts = tasks.stream().collect(Collectors.groupingBy(TaskItem::priority, Collectors.counting()));
        PieChart chart = new PieChart();
        counts.forEach((priority, count) -> chart.getData().add(new PieChart.Data(priority, count)));
        chart.getStyleClass().add("clean-chart");
        chart.setLegendVisible(true);
        chart.setLabelsVisible(false);
        chart.setPrefHeight(280);
        card.getChildren().add(chart);
        return card;
    }

    private void showUserDialog() {
        showUserDialog(null);
    }

    private void showUserDialog(UserAccount existing) {
        Dialog<UserInput> dialog = dialog(existing == null ? "Add Team Member" : "Edit Team Member");
        TextField name = field("Full name");
        name.setText(existing == null ? "" : existing.name());
        TextField username = field("Username");
        username.setText(existing == null ? "" : existing.username());
        TextField email = field("Email");
        email.setText(existing == null ? "" : existing.email());
        PasswordField password = new PasswordField();
        password.setPromptText("Temporary password");
        password.getStyleClass().add("search-field");
        TextField title = field("Role title");
        title.setText(existing == null ? "" : existing.title());
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(existing == null ? Role.MEMBER : existing.role());
        role.getStyleClass().add("search-field");
        CheckBox active = new CheckBox("Active account");
        active.getStyleClass().add("check-control");
        active.setSelected(existing == null || existing.active());
        VBox form = existing == null
                ? new VBox(12, name, username, email, password, title, role)
                : new VBox(12, name, username, email, title, role, active);
        dialog.getDialogPane().setContent(form);
        dialog.setResultConverter(button -> button.getButtonData() == ButtonBar.ButtonData.OK_DONE
                ? new UserInput(name.getText(), username.getText(), email.getText(), password.getText(), role.getValue(), title.getText(), active.isSelected()) : null);
        dialog.showAndWait().ifPresent(input -> {
            if (input.name().isBlank() || input.username().isBlank() || input.email().isBlank() || (existing == null && input.password().isBlank())) {
                showError("Name, username, email, and password are required.");
                return;
            }
            if (existing == null && !passwordStrong(input.password())) {
                showError("Password must be at least 8 characters and include a number.");
                return;
            }
            try {
                if (existing == null) {
                    Integer actorId = session == null ? null : session.user().id();
                    repository.addUser(input.name(), input.username(), input.email(), input.password(), input.role(), input.title(), actorId);
                    showLogin();
                } else {
                    repository.updateUser(existing.id(), input.name(), input.username(), input.email(), input.role(), input.title(), input.active(), session.user().id());
                    showPage("Team");
                }
            } catch (IllegalStateException exception) {
                showError(exception.getMessage());
            }
        });
    }

    private void showProjectDialog() {
        showProjectDialog(null);
    }

    private void showProjectDialog(Project existing) {
        Dialog<ProjectInput> dialog = dialog(existing == null ? "Create Project" : "Edit Project");
        TextField name = field("Project name");
        name.setText(existing == null ? "" : existing.name());
        TextArea description = new TextArea();
        description.setPromptText("Description");
        description.getStyleClass().add("search-field");
        description.setPrefRowCount(3);
        description.setText(existing == null ? "" : existing.description());
        ComboBox<EntityOption> manager = new ComboBox<>(FXCollections.observableArrayList(
                repository.users().stream().filter(UserAccount::active).map(user -> new EntityOption(user.id(), user.name())).toList()
        ));
        if (existing != null) {
            selectEntity(manager, existing.managerId());
        }
        manager.setPromptText("Manager");
        manager.getStyleClass().add("search-field");
        DatePicker due = new DatePicker(existing == null ? LocalDate.now().plusWeeks(2) : existing.dueDate());
        due.getStyleClass().add("search-field");
        ComboBox<String> priority = combo(List.of("Low", "Medium", "High", "Critical"), existing == null ? "Medium" : existing.priority());
        ComboBox<String> status = combo(List.of("Planning", "Active", "In Progress", "Testing", "Completed"), existing == null ? "Planning" : existing.status());
        status.getStyleClass().add("search-field");
        Spinner<Integer> progress = new Spinner<>(0, 100, existing == null ? 0 : existing.progress());
        Spinner<Integer> members = new Spinner<>(1, 250, existing == null ? 1 : existing.members());
        VBox form = new VBox(12, name, description, manager, due, priority, status, labelled("Progress", progress), labelled("Members", members));
        dialog.getDialogPane().setContent(form);
        dialog.setResultConverter(button -> button.getButtonData() == ButtonBar.ButtonData.OK_DONE
                ? new ProjectInput(name.getText(), description.getText(), manager.getValue(), due.getValue(), priority.getValue(), status.getValue(), progress.getValue(), members.getValue()) : null);
        dialog.showAndWait().ifPresent(input -> {
            if (input.name().isBlank() || input.manager() == null) {
                showError("Project name and manager are required.");
                return;
            }
            if (existing == null) {
                repository.addProject(input.name(), input.description(), input.manager().id(), input.dueDate(), input.priority(), input.status(), input.progress(), input.members(), session.user().id());
            } else {
                repository.updateProject(existing.id(), input.name(), input.description(), input.manager().id(), input.dueDate(), input.priority(), input.status(), input.progress(), input.members(), session.user().id());
            }
            showPage("Projects");
        });
    }

    private void showTaskDialog() {
        showTaskDialog(null);
    }

    private void showTaskDialog(TaskItem existing) {
        Dialog<TaskInput> dialog = dialog(existing == null ? "Create Task" : "Edit Task");
        TextField name = field("Task name");
        name.setText(existing == null ? "" : existing.name());
        TextArea description = new TextArea();
        description.setPromptText("Description");
        description.getStyleClass().add("search-field");
        description.setPrefRowCount(3);
        description.setText(existing == null ? "" : existing.description());
        ComboBox<EntityOption> project = new ComboBox<>(FXCollections.observableArrayList(
                repository.projects().stream().map(item -> new EntityOption(item.id(), item.name())).toList()
        ));
        if (existing != null && existing.projectId() != null) {
            selectEntity(project, existing.projectId());
        }
        project.setPromptText("Project");
        project.getStyleClass().add("search-field");
        ComboBox<EntityOption> assignee = new ComboBox<>(FXCollections.observableArrayList(
                repository.users().stream().filter(UserAccount::active).map(user -> new EntityOption(user.id(), user.name())).toList()
        ));
        if (existing != null && existing.assigneeId() != null) {
            selectEntity(assignee, existing.assigneeId());
        }
        assignee.setPromptText("Assignee");
        assignee.getStyleClass().add("search-field");
        ComboBox<String> priority = combo(List.of("Low", "Medium", "High", "Critical"), existing == null ? "Medium" : existing.priority());
        priority.getStyleClass().add("search-field");
        ComboBox<String> status = combo(List.of("To Do", "In Progress", "Review", "Done"), existing == null ? "To Do" : existing.status());
        status.getStyleClass().add("search-field");
        DatePicker due = new DatePicker(existing == null ? LocalDate.now().plusDays(7) : existing.dueDate());
        due.getStyleClass().add("search-field");
        TextField tag = field("Tag");
        tag.setText(existing == null ? "" : existing.tag());
        VBox form = new VBox(12, name, description, project, assignee, priority, status, due, tag);
        dialog.getDialogPane().setContent(form);
        dialog.setResultConverter(button -> button.getButtonData() == ButtonBar.ButtonData.OK_DONE
                ? new TaskInput(name.getText(), description.getText(), project.getValue(), assignee.getValue(), priority.getValue(), status.getValue(), due.getValue(), tag.getText()) : null);
        dialog.showAndWait().ifPresent(input -> {
            if (input.name().isBlank()) {
                showError("Task name is required.");
                return;
            }
            if (existing == null) {
                repository.addTask(input.name(), input.description(),
                        input.project() == null ? null : input.project().id(),
                        input.assignee() == null ? null : input.assignee().id(),
                        input.priority(), input.status(), input.dueDate(), input.tag(), session.user().id());
            } else {
                repository.updateTask(existing.id(), input.name(), input.description(),
                        input.project() == null ? null : input.project().id(),
                        input.assignee() == null ? null : input.assignee().id(),
                        input.priority(), input.status(), input.dueDate(), input.tag(), session.user().id());
            }
            showPage("Tasks");
        });
    }

    private Dialog dialog(String title) {
        Dialog dialog = new Dialog();
        dialog.setTitle(title);
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/com/celerio/styles.css").toExternalForm());
        dialog.getDialogPane().getStyleClass().add("dialog-pane");
        dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Save", ButtonBar.ButtonData.OK_DONE), ButtonType.CANCEL);
        return dialog;
    }

    private TextField field(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("search-field");
        return field;
    }

    private HBox labelled(String label, Control control) {
        HBox box = new HBox(12);
        box.setAlignment(Pos.CENTER_LEFT);
        Label text = new Label(label);
        text.getStyleClass().add("metric-label");
        if (control instanceof Spinner<?> spinner) {
            spinner.setEditable(true);
        }
        HBox.setHgrow(control, Priority.ALWAYS);
        box.getChildren().addAll(text, control);
        return box;
    }

    private VBox card() {
        VBox card = new VBox(18);
        card.getStyleClass().add("card");
        return card;
    }

    private VBox statCard(String title, String value, String trend, String icon) {
        VBox card = card();
        card.getStyleClass().add("stat-card");
        HBox top = new HBox();
        top.setAlignment(Pos.CENTER_LEFT);
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("stat-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label iconLabel = new Label(icon);
        iconLabel.getStyleClass().add("stat-icon");
        top.getChildren().addAll(titleLabel, spacer, iconLabel);
        Label valueLabel = new Label(value);
        valueLabel.getStyleClass().add("stat-value");
        Label trendLabel = new Label(trend);
        trendLabel.getStyleClass().add("trend-label");
        card.getChildren().addAll(top, valueLabel, trendLabel);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private HBox sectionHeader(String title, String subtitle) {
        HBox header = new HBox();
        header.setAlignment(Pos.CENTER_LEFT);
        VBox text = new VBox(4);
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("section-title");
        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.getStyleClass().add("section-subtitle");
        text.getChildren().addAll(titleLabel, subtitleLabel);
        header.getChildren().add(text);
        return header;
    }

    private HBox activity(String text, String timestamp) {
        HBox row = new HBox(12);
        row.getStyleClass().add("activity-row");
        row.setAlignment(Pos.CENTER_LEFT);
        Label icon = new Label("A");
        icon.getStyleClass().add("activity-icon");
        VBox copy = new VBox(3);
        Label body = new Label(text);
        body.getStyleClass().add("activity-text");
        Label time = new Label(formatTimestamp(timestamp));
        time.getStyleClass().add("muted-text");
        copy.getChildren().addAll(body, time);
        row.getChildren().addAll(icon, copy);
        return row;
    }

    private VBox metric(String number, String label) {
        VBox box = new VBox(3);
        box.getStyleClass().add("metric-card");
        Label numberLabel = new Label(number);
        numberLabel.getStyleClass().add("metric-number");
        Label textLabel = new Label(label);
        textLabel.getStyleClass().add("metric-label");
        box.getChildren().addAll(numberLabel, textLabel);
        return box;
    }

    private HBox progressRow(String label, double value, String fillClass) {
        HBox row = new HBox(14);
        row.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(label);
        name.getStyleClass().add("metric-label");
        name.setMinWidth(110);
        ProgressBar bar = new ProgressBar(value);
        bar.getStyleClass().addAll("project-progress", fillClass);
        HBox.setHgrow(bar, Priority.ALWAYS);
        Label percent = new Label(Math.round(value * 100) + "%");
        percent.getStyleClass().add("metric-number-small");
        row.getChildren().addAll(name, bar, percent);
        return row;
    }

    private HBox detailRow(String label, String value) {
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER_LEFT);
        Label key = new Label(label);
        key.getStyleClass().add("metric-label");
        key.setMinWidth(95);
        Label val = new Label(value == null || value.isBlank() ? "-" : value);
        val.getStyleClass().add("activity-text");
        row.getChildren().addAll(key, val);
        return row;
    }

    private VBox emptyCard(String title, String copy) {
        VBox card = card();
        card.setMinHeight(280);
        card.setAlignment(Pos.CENTER);
        Label label = new Label(title);
        label.getStyleClass().add("empty-title");
        Label text = new Label(copy);
        text.getStyleClass().add("muted-text");
        text.setWrapText(true);
        card.getChildren().addAll(label, text);
        return card;
    }

    private Label emptyContent(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("empty-content");
        label.setWrapText(true);
        return label;
    }

    private Button primaryButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("primary-button");
        return button;
    }

    private Button filterButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("filter-button");
        return button;
    }

    private Label avatar(String initial) {
        Label avatar = new Label(initial);
        avatar.getStyleClass().add("avatar");
        return avatar;
    }

    private List<Project> filteredProjects(List<Project> projects) {
        String term = searchTerm();
        if (term.isBlank()) {
            return projects;
        }
        return projects.stream()
                .filter(project -> contains(project.name(), term) || contains(project.description(), term)
                        || contains(project.managerName(), term) || contains(project.status(), term))
                .toList();
    }

    private List<TaskItem> filteredTasks(List<TaskItem> tasks) {
        String term = searchTerm();
        if (term.isBlank()) {
            return tasks;
        }
        return tasks.stream()
                .filter(task -> contains(task.name(), term) || contains(task.projectName(), term)
                        || contains(task.assigneeName(), term) || contains(task.priority(), term)
                        || contains(task.status(), term) || contains(task.tag(), term))
                .toList();
    }

    private List<UserAccount> filteredUsers(List<UserAccount> users) {
        String term = searchTerm();
        if (term.isBlank()) {
            return users;
        }
        return users.stream()
                .filter(user -> contains(user.name(), term) || contains(user.email(), term)
                        || contains(user.role().label(), term) || contains(user.title(), term))
                .toList();
    }

    private String searchTerm() {
        return globalSearch == null ? "" : globalSearch.getText().trim().toLowerCase();
    }

    private boolean contains(String value, String term) {
        return value != null && value.toLowerCase().contains(term);
    }

    private <T> ComboBox<T> combo(List<T> items, T selected) {
        ComboBox<T> combo = new ComboBox<>(FXCollections.observableArrayList(items));
        combo.getStyleClass().add("search-field");
        if (selected != null && items.contains(selected)) {
            combo.setValue(selected);
        } else if (!items.isEmpty()) {
            combo.setValue(items.get(0));
        }
        return combo;
    }

    private List<String> projectFilterOptions() {
        List<String> options = repository.projects().stream().map(Project::name).sorted().toList();
        List<String> filterOptions = FXCollections.observableArrayList();
        filterOptions.add("All");
        filterOptions.addAll(options);
        return filterOptions;
    }

    private List<String> userFilterOptions() {
        List<String> options = repository.users().stream().map(UserAccount::name).sorted().toList();
        List<String> filterOptions = FXCollections.observableArrayList();
        filterOptions.add("All");
        filterOptions.addAll(options);
        return filterOptions;
    }

    private void showRegister() {
        showUserDialog();
    }

    private void showProjectDetails(Project project) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Project Details");
        alert.setHeaderText(project.name());
        alert.setContentText("Manager: " + project.managerName() + "\nStatus: " + project.status() + "\nPriority: " + project.priority() + "\nDue: " + formatDate(project.dueDate()));
        alert.showAndWait();
    }

    private void showProfileDialog() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Edit Profile");
        alert.setHeaderText("Profile editing is not implemented yet.");
        alert.setContentText("Please use the team management workflow to update profile information.");
        alert.showAndWait();
    }

    private void showChangePasswordDialog() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Change Password");
        alert.setHeaderText("Password change is not implemented yet.");
        alert.setContentText("Password change will be available in a future update.");
        alert.showAndWait();
    }

    private void applyTheme() {
        preferences.putBoolean("darkMode", darkMode);
        if (appHost.getScene() != null) {
            appHost.getScene().getRoot().pseudoClassStateChanged(PseudoClass.getPseudoClass("dark"), darkMode);
        }
    }

    private void confirm(String title, String text, Runnable action) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(text);
        alert.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        alert.showAndWait().filter(response -> response == ButtonType.OK).ifPresent(response -> action.run());
    }

    private void selectEntity(ComboBox<EntityOption> combo, Integer id) {
        if (id == null) {
            return;
        }
        combo.getItems().stream().filter(option -> option.id() == id).findFirst().ifPresent(combo::setValue);
    }

    private boolean passwordStrong(String password) {
        return password != null && password.length() >= 8 && password.chars().anyMatch(Character::isDigit);
    }

    private void addCell(GridPane table, String text, int column, int row, String badgeClass) {
        Label cell = new Label(text);
        cell.getStyleClass().add("table-cell");
        if (badgeClass != null) {
            cell.getStyleClass().addAll("badge", badgeClass);
        }
        table.add(cell, column, row);
    }

    private String liveLabel(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s") + " from the database";
    }

    private String roleDescription(Role role) {
        return switch (role) {
            case ADMIN -> "Full access to users, projects, tasks, reports, and settings.";
            case MANAGER -> "Can create projects and tasks, review team delivery, and inspect reports.";
            case MEMBER -> "Can create and manage task work while viewing project context.";
            case VIEWER -> "Read-only access to workspace dashboards and reports.";
        };
    }

    private String itemIcon(String item) {
        return switch (item) {
            case "Dashboard" -> "D";
            case "Projects" -> "P";
            case "Tasks" -> "T";
            case "Calendar" -> "C";
            case "Team" -> "M";
            case "Reports" -> "R";
            case "Notifications" -> "N";
            case "Settings" -> "S";
            default -> "L";
        };
    }

    private String badgeClass(String status) {
        return switch (status) {
            case "Completed", "Done" -> "completed-badge";
            case "Active" -> "active-badge";
            case "In Progress", "Review" -> "progress-badge";
            case "Delayed", "To Do" -> "delayed-badge";
            default -> "neutral-badge";
        };
    }

    private String priorityClass(String priority) {
        return switch (priority) {
            case "Critical" -> "critical-badge";
            case "High" -> "delayed-badge";
            case "Medium" -> "progress-badge";
            default -> "active-badge";
        };
    }

    private String roleClass(Role role) {
        return switch (role) {
            case ADMIN -> "critical-badge";
            case MANAGER -> "active-badge";
            case MEMBER -> "progress-badge";
            case VIEWER -> "neutral-badge";
        };
    }

    private String formatDate(LocalDate date) {
        return date == null ? "-" : date.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"));
    }

    private String formatTimestamp(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return LocalDateTime.parse(value).format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm"));
    }

    private String shortName(String name) {
        String[] parts = name.split("\\s+");
        return parts.length == 0 ? name : parts[0];
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Celerio");
        alert.setHeaderText("Action could not be completed");
        alert.setContentText(message);
        alert.showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }

    private record EntityOption(int id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record UserInput(String name, String username, String email, String password, Role role, String title, boolean active) {
    }

    private record ProjectInput(String name, String description, EntityOption manager, LocalDate dueDate, String priority, String status, int progress, int members) {
    }

    private record TaskInput(String name, String description, EntityOption project, EntityOption assignee, String priority, String status, LocalDate dueDate, String tag) {
    }
}
