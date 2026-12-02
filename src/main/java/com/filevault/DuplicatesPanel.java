package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.util.StringJoiner;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

public class DuplicatesPanel extends JPanel {
    private final AppState appState;
    private final DefaultTableModel tableModel;
    private final JLabel summary = new JLabel();

    public DuplicatesPanel() {
        this(new AppState());
    }

    public DuplicatesPanel(AppState appState) {
        this.appState = appState;
        tableModel = new DefaultTableModel(new Object[]{"Size", "Copies", "Files"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = new JTable(tableModel);
        table.setRowHeight(32);

        setLayout(new BorderLayout(0, 20));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(28, 30, 30, 30));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(DashboardPanel.label("Duplicate files", 20, Font.BOLD, Color.WHITE), BorderLayout.WEST);
        JButton scan = new JButton("Scan duplicates");
        scan.setBackground(new Color(45, 93, 150));
        scan.setForeground(Color.WHITE);
        heading.add(scan, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);
        summary.setForeground(new Color(142, 149, 164));
        content.add(summary, BorderLayout.NORTH);
        content.add(new JScrollPane(table), BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);

        scan.addActionListener(event -> {
            scan.setEnabled(false);
            scan.setText("Scanning...");
            SwingWorker<Void, Void> worker = new SwingWorker<>() {
                @Override protected Void doInBackground() {
                    appState.scanDuplicates();
                    return null;
                }
                @Override protected void done() {
                    scan.setEnabled(true);
                    scan.setText("Scan duplicates");
                }
            };
            worker.execute();
        });
        appState.addListener(this::refresh);
        refresh();
    }

    private void refresh() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            tableModel.setRowCount(0);
            long duplicateSize = 0;
            for (AppState.DuplicateGroup group : appState.getDuplicates()) {
                duplicateSize += group.size() * (group.paths().size() - 1);
                StringJoiner names = new StringJoiner("\n");
                group.paths().forEach(path -> names.add(path.toString()));
                tableModel.addRow(new Object[]{
                        DashboardPanel.formatSize(group.size()),
                        group.paths().size(),
                        names.toString()
                });
            }
            summary.setText(appState.getDuplicates().size() + " duplicate groups • "
                    + DashboardPanel.formatSize(duplicateSize) + " recoverable");
        });
    }
}
