package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileSystemView;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class AppsPanel extends JPanel {
    private final AppState appState;
    private final Map<Path, Icon> iconCache = new HashMap<>();
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Application", "Installed size", "Install location", "Icon path",
                    "Uninstall command", "App record"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);
    private final JTextField searchField = new JTextField();
    private final JLabel status = new JLabel();
    private final JButton openFolder = new JButton("Open folder");
    private final JButton uninstall = new JButton("Uninstall");

    public AppsPanel(AppState appState) {
        this.appState = appState;
        table.setRowHeight(30);
        table.setAutoCreateRowSorter(true);
        table.getColumnModel().getColumn(0).setCellRenderer(new ApplicationNameRenderer());
        table.removeColumn(table.getColumnModel().getColumn(5));
        table.removeColumn(table.getColumnModel().getColumn(4));
        table.removeColumn(table.getColumnModel().getColumn(3));
        setLayout(new BorderLayout(0, 18));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(22, 22, 24, 22));

        JPanel heading = new JPanel(new GridLayout(0, 1, 0, 8));
        heading.setOpaque(false);
        heading.add(DashboardPanel.label("Installed applications", 20, Font.BOLD, Color.WHITE),
                BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        actions.setOpaque(false);
        JButton refresh = new JButton("Refresh apps");
        openFolder.setEnabled(false);
        uninstall.setEnabled(false);
        actions.add(openFolder);
        actions.add(uninstall);
        actions.add(refresh);
        heading.add(actions);
        add(heading, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);
        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        searchField.putClientProperty("JTextField.placeholderText", "Search apps or install locations");
        toolbar.add(searchField, BorderLayout.CENTER);
        status.setForeground(new Color(142, 149, 164));
        toolbar.add(status, BorderLayout.EAST);
        content.add(toolbar, BorderLayout.NORTH);
        content.add(new JScrollPane(table), BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);

        refresh.addActionListener(event -> loadApps(refresh));
        openFolder.addActionListener(event -> openSelectedLocation());
        uninstall.addActionListener(event -> uninstallSelectedApp());
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { refreshTable(); }
            @Override public void removeUpdate(DocumentEvent event) { refreshTable(); }
            @Override public void changedUpdate(DocumentEvent event) { refreshTable(); }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    openSelectedLocation();
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                showContextMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showContextMenu(event);
            }
        });
        table.getSelectionModel().addListSelectionListener(event -> updateActionButtons());
        appState.addListener(this::refreshTable);
        loadApps(refresh);
    }

    private void loadApps(JButton refresh) {
        refresh.setEnabled(false);
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws IOException {
                appState.refreshInstalledApps();
                return null;
            }

            @Override
            protected void done() {
                refresh.setEnabled(true);
                try {
                    get();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showError("Installed app discovery was interrupted.");
                } catch (java.util.concurrent.ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    showError(cause == null ? ex.getMessage() : cause.getMessage());
                }
            }
        };
        worker.execute();
    }

    private void refreshTable() {
        SwingUtilities.invokeLater(() -> {
            tableModel.setRowCount(0);
            String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
            Set<String> countedLocations = new HashSet<>();
            long totalSize = 0;
            int visibleCount = 0;
            for (AppState.InstalledApp app : appState.getInstalledApps()) {
                String location = app.installLocation() == null
                        ? "Install location not reported" : app.installLocation().toString();
                if (!query.isEmpty()
                        && !app.name().toLowerCase(Locale.ROOT).contains(query)
                        && !location.toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                tableModel.addRow(new Object[]{
                        app.name(),
                        app.sizeBytes() > 0 ? DashboardPanel.formatSize(app.sizeBytes()) : "Size unavailable",
                        location,
                        app.iconLocation(),
                        app.uninstallCommand(),
                        app
                });
                visibleCount++;
                String locationKey = app.installLocation() == null
                        ? app.name().toLowerCase(Locale.ROOT)
                        : app.installLocation().toString().toLowerCase(Locale.ROOT);
                if (countedLocations.add(locationKey)) {
                    totalSize += app.sizeBytes();
                }
            }
            if (appState.isIndexingApps()) {
                status.setText("Reading installed apps and measuring install folders...");
            } else if (visibleCount == 0) {
                status.setText("No matching installed apps");
            } else {
                status.setText(visibleCount + " apps • " + DashboardPanel.formatSize(totalSize)
                        + " estimated • app data excluded");
            }
        });
    }

    private void openSelectedLocation() {
        AppState.InstalledApp app = selectedApp();
        if (app == null) {
            return;
        }
        if (app.installLocation() == null) {
            showError("This app does not report an install location.");
            return;
        }
        openPath(app.installLocation());
    }

    private AppState.InstalledApp selectedApp() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(selectedRow);
        Object value = tableModel.getValueAt(modelRow, 5);
        return value instanceof AppState.InstalledApp app ? app : null;
    }

    private void updateActionButtons() {
        AppState.InstalledApp app = selectedApp();
        openFolder.setEnabled(app != null && app.installLocation() != null);
        uninstall.setEnabled(app != null && app.uninstallCommand() != null);
    }

    private void openSelectedApplication() {
        AppState.InstalledApp app = selectedApp();
        if (app == null || !isLaunchTarget(app.iconLocation())) {
            showError("This app does not report a launchable executable or shortcut.");
            return;
        }
        openPath(app.iconLocation());
    }

    private boolean isLaunchTarget(Path path) {
        if (path == null || path.getFileName() == null) {
            return false;
        }
        String filename = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return filename.endsWith(".exe") || filename.endsWith(".lnk") || filename.endsWith(".com");
    }

    private void openPath(Path path) {
        try {
            if (!Desktop.isDesktopSupported()) {
                throw new IOException("Opening folders is not supported on this system.");
            }
            Desktop.getDesktop().open(path.toFile());
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            showError(ex.getMessage());
        }
    }

    private void uninstallSelectedApp() {
        AppState.InstalledApp app = selectedApp();
        if (app == null || app.uninstallCommand() == null) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Start the registered uninstaller for " + app.name() + "?\n\n"
                        + "The uninstall process may remove this app from the computer.",
                "Uninstall application", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            List<String> command = parseWindowsCommandLine(app.uninstallCommand());
            if (command.isEmpty()) {
                throw new IOException("The app has no usable uninstall command.");
            }
            new ProcessBuilder(command).start();
        } catch (IOException ex) {
            showError("Could not start the uninstaller: " + ex.getMessage());
        }
    }

    private List<String> parseWindowsCommandLine(String commandLine) {
        List<String> arguments = new ArrayList<>();
        StringBuilder argument = new StringBuilder();
        boolean quoted = false;
        boolean started = false;
        for (int i = 0; i < commandLine.length();) {
            char current = commandLine.charAt(i);
            if (current == '\\') {
                int start = i;
                while (i < commandLine.length() && commandLine.charAt(i) == '\\') {
                    i++;
                }
                int slashCount = i - start;
                if (i < commandLine.length() && commandLine.charAt(i) == '"') {
                    argument.append("\\".repeat(slashCount / 2));
                    if (slashCount % 2 == 1) {
                        argument.append('"');
                    } else {
                        quoted = !quoted;
                    }
                    i++;
                } else {
                    argument.append("\\".repeat(slashCount));
                }
                started = true;
            } else if (current == '"') {
                quoted = !quoted;
                started = true;
                i++;
            } else if (Character.isWhitespace(current) && !quoted) {
                if (started) {
                    arguments.add(argument.toString());
                    argument.setLength(0);
                    started = false;
                }
                i++;
            } else {
                argument.append(current);
                started = true;
                i++;
            }
        }
        if (started) {
            arguments.add(argument.toString());
        }
        return arguments;
    }

    private void showContextMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int row = table.rowAtPoint(event.getPoint());
        if (row < 0) {
            return;
        }
        table.setRowSelectionInterval(row, row);
        AppState.InstalledApp app = selectedApp();
        if (app == null) {
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem("Open application");
        open.setEnabled(isLaunchTarget(app.iconLocation()));
        open.addActionListener(action -> openSelectedApplication());
        menu.add(open);
        JMenuItem openFolderMenu = new JMenuItem("Open install folder");
        openFolderMenu.setEnabled(app.installLocation() != null);
        openFolderMenu.addActionListener(action -> openPath(app.installLocation()));
        menu.add(openFolderMenu);
        JMenuItem copyPath = new JMenuItem("Copy install path");
        copyPath.setEnabled(app.installLocation() != null);
        copyPath.addActionListener(action -> copyInstallPath(app.installLocation()));
        menu.add(copyPath);
        menu.addSeparator();
        JMenuItem properties = new JMenuItem("Properties");
        properties.addActionListener(action -> showAppProperties(app));
        menu.add(properties);
        if (app.uninstallCommand() != null) {
            menu.addSeparator();
            JMenuItem uninstallMenu = new JMenuItem("Uninstall...");
            uninstallMenu.addActionListener(action -> uninstallSelectedApp());
            menu.add(uninstallMenu);
        }
        menu.show(table, event.getX(), event.getY());
    }

    private void copyInstallPath(Path path) {
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(path.toString()), null);
        } catch (IllegalStateException | SecurityException | UnsupportedOperationException ex) {
            showError("Could not copy the path: " + ex.getMessage());
        }
    }

    private void showAppProperties(AppState.InstalledApp app) {
        String location = app.installLocation() == null
                ? "Not reported" : app.installLocation().toString();
        String size = app.sizeBytes() > 0
                ? DashboardPanel.formatSize(app.sizeBytes()) : "Unavailable";
        JOptionPane.showMessageDialog(this,
                "Application: " + app.name() + "\n\nInstall location: " + location
                        + "\nInstalled size: " + size + "\n\nPer-user app data is not included.",
                "Application properties", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Apps", JOptionPane.ERROR_MESSAGE);
    }

    private Icon getApplicationIcon(Path iconLocation) {
        if (iconLocation == null || !Files.isRegularFile(iconLocation)) {
            return new AppIcon(AppIcon.Kind.APPLICATION);
        }
        try {
            Icon icon = iconCache.get(iconLocation);
            if (icon == null) {
                icon = FileSystemView.getFileSystemView().getSystemIcon(iconLocation.toFile());
                if (icon != null) {
                    iconCache.put(iconLocation, icon);
                }
            }
            return icon == null ? new AppIcon(AppIcon.Kind.APPLICATION) : icon;
        } catch (SecurityException ex) {
            return new AppIcon(AppIcon.Kind.APPLICATION);
        }
    }

    private final class ApplicationNameRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            int modelRow = table.convertRowIndexToModel(row);
            Object iconPath = tableModel.getValueAt(modelRow, 3);
            label.setIcon(iconPath instanceof Path path ? getApplicationIcon(path)
                    : new AppIcon(AppIcon.Kind.APPLICATION));
            label.setIconTextGap(10);
            return label;
        }
    }
}
