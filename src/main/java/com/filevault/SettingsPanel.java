package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

public class SettingsPanel extends JPanel {
    private final AppState appState;
    private final JTextField backupLocation = new JTextField();

    public SettingsPanel() {
        this(new AppState());
    }

    public SettingsPanel(AppState appState) {
        this.appState = appState;

        setLayout(new BorderLayout(0, 20));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(22, 22, 24, 22));
        add(DashboardPanel.label("Settings", 20, Font.BOLD, Color.WHITE), BorderLayout.NORTH);
        JPanel content = DashboardPanel.cardPanel();
        content.setLayout(new BorderLayout(0, 16));

        JCheckBox startWithSystem = new JCheckBox("Start FileVault at Windows sign-in (runs in tray)",
                appState.isStartWithSystem());
        JCheckBox notifications = new JCheckBox("Show desktop notifications",
                appState.isDesktopNotifications());
        JCheckBox confirmDelete = new JCheckBox("Confirm before deleting files",
                appState.isConfirmBeforeDelete());
        for (JCheckBox checkBox : new JCheckBox[]{startWithSystem, notifications, confirmDelete}) {
            checkBox.setForeground(Color.WHITE);
            checkBox.setOpaque(false);
        }

        JPanel options = new JPanel();
        options.setOpaque(false);
        options.setLayout(new java.awt.GridLayout(0, 1, 0, 10));
        options.add(startWithSystem);
        JLabel startupNote = new JLabel("Starts a background scan; open or exit FileVault from the tray icon.");
        startupNote.setForeground(new Color(142, 149, 164));
        options.add(startupNote);
        options.add(notifications);
        options.add(confirmDelete);
        content.add(options, BorderLayout.NORTH);

        JPanel backupPanel = new JPanel(new BorderLayout(8, 8));
        backupPanel.setOpaque(false);
        JLabel backupLabel = new JLabel("Default backup location");
        backupLabel.setForeground(new Color(174, 180, 193));
        backupLocation.setText(appState.getBackupLocation());
        JButton browse = new JButton("Browse");
        backupPanel.add(backupLabel, BorderLayout.NORTH);
        backupPanel.add(backupLocation, BorderLayout.CENTER);
        backupPanel.add(browse, BorderLayout.EAST);
        content.add(backupPanel, BorderLayout.CENTER);

        JButton save = new JButton("Save settings");
        save.setBackground(new Color(45, 93, 150));
        save.setForeground(Color.WHITE);
        JPanel footer = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT));
        footer.setOpaque(false);
        footer.add(save);
        content.add(footer, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);

        browse.addActionListener(event -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                backupLocation.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        save.addActionListener(event -> {
            try {
                appState.setBackupLocation(backupLocation.getText().trim());
                appState.setStartWithSystem(startWithSystem.isSelected());
                appState.setDesktopNotifications(notifications.isSelected());
                appState.setConfirmBeforeDelete(confirmDelete.isSelected());
                appState.saveSettings();
                JOptionPane.showMessageDialog(this, "Settings saved.", "FileVault",
                        JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to save settings",
                        JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
