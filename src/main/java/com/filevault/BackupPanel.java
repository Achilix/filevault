package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;

public class BackupPanel extends JPanel {
    private final AppState appState;
    private final JLabel status = new JLabel();

    public BackupPanel() {
        this(new AppState());
    }

    public BackupPanel(AppState appState) {
        this.appState = appState;

        setLayout(new BorderLayout(0, 20));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(28, 30, 30, 30));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(DashboardPanel.label("Backup", 20, Font.BOLD, Color.WHITE), BorderLayout.WEST);
        JButton newBackup = new JButton("+ New backup");
        newBackup.setBackground(new Color(45, 93, 150));
        newBackup.setForeground(Color.WHITE);
        heading.add(newBackup, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
        JPanel content = DashboardPanel.cardPanel();
        content.setLayout(new BorderLayout());
        status.setForeground(new Color(142, 149, 164));
        content.add(status, BorderLayout.NORTH);
        JButton chooseFolders = new JButton("Choose folders and create backup");
        content.add(chooseFolders, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);

        chooseFolders.addActionListener(event -> createBackup(newBackup));
        appState.addListener(this::refresh);
        refresh();
    }

    private void createBackup(JButton newBackup) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setMultiSelectionEnabled(true);
        chooser.setDialogTitle("Select folders or files to back up");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        List<Path> sources = new ArrayList<>();
        for (java.io.File file : chooser.getSelectedFiles()) {
            sources.add(file.toPath());
        }
        newBackup.setEnabled(false);
        status.setText("Creating backup...");
        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override protected String doInBackground() throws IOException {
                return appState.createBackup(sources);
            }
            @Override protected void done() {
                newBackup.setEnabled(true);
                try {
                    String destination = get();
                    JOptionPane.showMessageDialog(BackupPanel.this,
                            "Backup created at:\n" + destination,
                            "Backup complete", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(BackupPanel.this,
                            ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage(),
                            "Backup failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private void refresh() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (appState.getLastBackup() == null) {
                status.setText("<html><b>No backups yet</b><br><br>Choose files or folders to create your first backup.</html>");
            } else {
                status.setText("<html><b>Latest backup completed</b><br><br>"
                        + appState.getLastBackup() + "<br><br>"
                        + "Destination: " + appState.getBackupLocation() + "</html>");
            }
        });
    }
}
