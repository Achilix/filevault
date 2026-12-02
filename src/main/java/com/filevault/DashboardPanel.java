package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

public class DashboardPanel extends JPanel {
    private static final Color SURFACE = new Color(31, 33, 40);
    private static final Color MUTED = new Color(142, 149, 164);
    private final AppState appState;
    private final JPanel stats;
    private final JPanel lowerSections;
    private final JLabel description = new JLabel();

    public DashboardPanel() {
        this(new AppState());
    }

    public DashboardPanel(AppState appState) {
        this.appState = appState;
        setLayout(new BorderLayout(0, 22));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(28, 30, 30, 30));

        JPanel intro = new JPanel(new BorderLayout());
        intro.setOpaque(false);
        JLabel welcome = new JLabel("Good evening");
        welcome.setFont(AppStyle.font(Font.BOLD, 24));
        welcome.setForeground(Color.WHITE);
        intro.add(welcome, BorderLayout.NORTH);
        description.setText("Here is an overview of your FileVault workspace.");
        description.setFont(AppStyle.font(Font.PLAIN, 13));
        description.setForeground(MUTED);
        intro.add(description, BorderLayout.CENTER);
        JButton addFolder = new JButton("+ Add folder");
        addFolder.setForeground(Color.WHITE);
        addFolder.setBackground(new Color(45, 93, 150));
        addFolder.addActionListener(event -> chooseFolder(addFolder));
        intro.add(addFolder, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(0, 22));
        content.setOpaque(false);
        stats = createStats();
        lowerSections = createLowerSections();
        content.add(stats, BorderLayout.NORTH);
        content.add(lowerSections, BorderLayout.CENTER);
        add(intro, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        appState.addListener(this::refresh);
        refresh();
    }

    private JPanel createStats() {
        JPanel stats = new JPanel(new GridLayout(1, 4, 14, 0));
        stats.setOpaque(false);
        return stats;
    }

    private JPanel statCard(String title, String value, String detail, Color accent) {
        JPanel card = cardPanel();
        card.setLayout(new BorderLayout(0, 8));
        JLabel titleLabel = label(title, 10, Font.BOLD, MUTED);
        JLabel valueLabel = label(value, 25, Font.BOLD, Color.WHITE);
        JLabel detailLabel = label(detail, 11, Font.PLAIN, accent);
        card.add(titleLabel, BorderLayout.NORTH);
        card.add(valueLabel, BorderLayout.CENTER);
        card.add(detailLabel, BorderLayout.SOUTH);
        return card;
    }

    private JPanel createLowerSections() {
        JPanel sections = new JPanel(new GridLayout(1, 2, 14, 0));
        sections.setOpaque(false);
        return sections;
    }

    private void refresh() {
        SwingUtilities.invokeLater(() -> {
            description.setText(appState.isIndexing()
                    ? "Indexing " + appState.getRoots().size() + " drive(s). Large drives may take a while."
                    : "Indexed files >= 1 MB from " + appState.getRoots().size() + " drive(s).");
            stats.removeAll();
            stats.add(statCard("TOTAL INDEXED FILES",
                    String.format("%,d", appState.getIndexedFiles().size()),
                    "Files >= 1 MB",
                    new Color(83, 163, 255)));
            JPanel indexedSizeCard = statCard("INDEXED FILE SIZE", formatSize(appState.getTotalSize()),
                    "Sum of files >= 1 MB",
                    new Color(167, 127, 255));
            indexedSizeCard.setToolTipText(
                    "Sum of indexed files at least 1 MB. This is not the total used space on your drives.");
            stats.add(indexedSizeCard);
            stats.add(statCard("DUPLICATE FILES",
                    String.format("%,d", appState.getDuplicates().size()),
                    "Duplicate groups found", new Color(255, 174, 89)));
            String backupDetail = appState.getLastBackup() == null
                    ? "No backups yet"
                    : "Last backup " + appState.getLastBackup().toLocalDate();
            stats.add(statCard("BACKUP STATUS", appState.getLastBackup() == null ? "None" : "Complete",
                    backupDetail, new Color(92, 207, 151)));
            stats.revalidate();
            stats.repaint();

            lowerSections.removeAll();
            lowerSections.add(createDriveUsageSection());
            lowerSections.add(createLargestFoldersSection());
            lowerSections.revalidate();
            lowerSections.repaint();
        });
    }

    private JPanel createDriveUsageSection() {
        JPanel drives = section("Drive space");
        List<AppState.DriveUsage> usage = appState.getDriveUsage();
        if (usage.isEmpty()) {
            drives.add(row("No drives available", "Drive capacity could not be read"));
            return drives;
        }
        for (AppState.DriveUsage drive : usage) {
            long used = Math.max(0, drive.totalBytes() - drive.usableBytes());
            int percent = drive.totalBytes() == 0 ? 0
                    : (int) Math.min(100, Math.round(100.0 * used / drive.totalBytes()));
            JPanel driveRow = new JPanel(new BorderLayout(0, 6));
            driveRow.setOpaque(false);
            driveRow.add(label(drive.root() + "  •  " + formatSize(used) + " used of "
                    + formatSize(drive.totalBytes()), 12, Font.PLAIN, Color.WHITE), BorderLayout.NORTH);
            JProgressBar usageBar = new JProgressBar(0, 100);
            usageBar.setValue(percent);
            usageBar.setStringPainted(false);
            usageBar.setForeground(percent >= 90 ? new Color(238, 116, 105) : new Color(83, 163, 255));
            driveRow.add(usageBar, BorderLayout.CENTER);
            drives.add(driveRow);
        }
        return drives;
    }

    private JPanel createLargestFoldersSection() {
        JPanel folders = section("Largest folders");
        Map<Path, long[]> sizes = new java.util.HashMap<>();
        for (AppState.IndexedFile file : appState.getIndexedFiles()) {
            Path folder = file.path().getParent();
            if (folder != null) {
                long[] summary = sizes.computeIfAbsent(folder, path -> new long[2]);
                summary[0]++;
                summary[1] += file.size();
            }
        }
        List<Map.Entry<Path, long[]>> largest = new ArrayList<>(sizes.entrySet());
        largest.sort((left, right) -> Long.compare(right.getValue()[1], left.getValue()[1]));
        if (largest.isEmpty()) {
            folders.add(row("No large folders yet", "Folders appear after indexing completes"));
        } else {
            for (Map.Entry<Path, long[]> entry : largest.stream().limit(5).toList()) {
                Path path = entry.getKey();
                Path name = path.getFileName();
                folders.add(row(name == null ? path.toString() : name.toString(),
                        formatSize(entry.getValue()[1]) + "  •  "
                                + entry.getValue()[0] + " large files  •  " + path.getParent()));
            }
        }
        return folders;
    }

    private void chooseFolder(JButton addFolder) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose a folder to index");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        addFolder.setEnabled(false);
        addFolder.setText("Indexing...");
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws IOException {
                appState.addRoot(chooser.getSelectedFile().toPath());
                return null;
            }

            @Override
            protected void done() {
                addFolder.setEnabled(true);
                addFolder.setText("+ Add folder");
                try {
                    get();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    JOptionPane.showMessageDialog(DashboardPanel.this,
                            "Folder indexing was interrupted.", "Indexing failed",
                            JOptionPane.ERROR_MESSAGE);
                } catch (java.util.concurrent.ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    JOptionPane.showMessageDialog(DashboardPanel.this,
                            cause == null ? ex.getMessage() : cause.getMessage(),
                            "Unable to index folder", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double size = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        int unit = -1;
        do {
            size /= 1024;
            unit++;
        } while (size >= 1024 && unit < units.length - 1);
        return String.format("%.1f %s", size, units[unit]);
    }
    private JPanel section(String title) {
        JPanel section = cardPanel();
        section.setLayout(new GridLayout(0, 1, 0, 14));
        section.add(label(title, 15, Font.BOLD, Color.WHITE));
        return section;
    }

    private JLabel row(String title, String detail) {
        JLabel row = label("<html><b>" + title + "</b><br><font color='#8e95a4'>" + detail + "</font></html>",
                12, Font.PLAIN, Color.WHITE);
        row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(54, 57, 67)));
        return row;
    }

    static JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(SURFACE);
        panel.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        panel.setMinimumSize(new Dimension(180, 110));
        return panel;
    }

    static JLabel label(String text, int size, int style, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(AppStyle.font(style, size));
        label.setForeground(color);
        return label;
    }
}
