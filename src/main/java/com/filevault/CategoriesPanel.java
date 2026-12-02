package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.awt.datatransfer.StringSelection;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

public class CategoriesPanel extends JPanel {
    private final AppState appState;
    private final DefaultTableModel tableModel;

    public CategoriesPanel() {
        this(new AppState());
    }

    public CategoriesPanel(AppState appState) {
        this.appState = appState;
        tableModel = new DefaultTableModel(new Object[]{"Category", "Files", "Total size"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = new JTable(tableModel);
        table.setRowHeight(32);

        setLayout(new BorderLayout(0, 20));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(28, 30, 30, 30));
        add(DashboardPanel.label("Categories", 20, Font.BOLD, Color.WHITE), BorderLayout.NORTH);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(new JScrollPane(table), BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    int row = table.rowAtPoint(event.getPoint());
                    if (row >= 0) {
                        int modelRow = table.convertRowIndexToModel(row);
                        Object value = tableModel.getValueAt(modelRow, 0);
                        if (value instanceof String category && !category.equals("No categories")) {
                            showCategoryFiles(category);
                        }
                    }
                }
            }
        });
        appState.addListener(this::refresh);
        refresh();
    }

    private void showCategoryFiles(String category) {
        List<AppState.IndexedFile> files = appState.getIndexedFiles().stream()
                .filter(file -> file.category().equals(category))
                .sorted(Comparator.comparing(file -> file.path().toString(),
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
        DefaultTableModel filesModel = new DefaultTableModel(
                new Object[]{"File", "Type", "Size", "Location", "File record"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        for (AppState.IndexedFile file : files) {
            filesModel.addRow(new Object[]{
                    file.path().getFileName(),
                    fileType(file.path()),
                    DashboardPanel.formatSize(file.size()),
                    file.path().getParent(),
                    file
            });
        }

        JTable filesTable = new JTable(filesModel);
        filesTable.setRowHeight(28);
        filesTable.setAutoCreateRowSorter(true);
        filesTable.removeColumn(filesTable.getColumnModel().getColumn(4));

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this),
                category + " files", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout(0, 10));
        dialog.add(new javax.swing.JLabel("Indexed " + category.toLowerCase(Locale.ROOT)
                + " files (" + files.size() + ")", javax.swing.JLabel.LEADING), BorderLayout.NORTH);
        dialog.add(new JScrollPane(filesTable), BorderLayout.CENTER);
        JPanel actions = new JPanel();
        JButton open = new JButton("Open");
        JButton openFolder = new JButton("Open containing folder");
        JButton close = new JButton("Close");
        open.setEnabled(false);
        openFolder.setEnabled(false);
        filesTable.getSelectionModel().addListSelectionListener(event -> {
            AppState.IndexedFile selected = selectedFile(filesTable, filesModel);
            open.setEnabled(selected != null);
            openFolder.setEnabled(selected != null && selected.path().getParent() != null);
        });
        open.addActionListener(event -> openSelectedFile(filesTable, filesModel));
        openFolder.addActionListener(event -> openSelectedFolder(filesTable, filesModel));
        close.addActionListener(event -> dialog.dispose());
        actions.add(open);
        actions.add(openFolder);
        actions.add(close);
        dialog.add(actions, BorderLayout.SOUTH);
        filesTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    openSelectedFile(filesTable, filesModel);
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                showFileContextMenu(event, filesTable, filesModel);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showFileContextMenu(event, filesTable, filesModel);
            }
        });
        dialog.setSize(900, 520);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private AppState.IndexedFile selectedFile(JTable table, DefaultTableModel model) {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(selectedRow);
        Object value = model.getValueAt(modelRow, 4);
        return value instanceof AppState.IndexedFile file ? file : null;
    }

    private void showFileContextMenu(MouseEvent event, JTable table, DefaultTableModel model) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int row = table.rowAtPoint(event.getPoint());
        if (row < 0) {
            return;
        }
        table.setRowSelectionInterval(row, row);
        AppState.IndexedFile file = selectedFile(table, model);
        if (file == null) {
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem("Open file");
        open.addActionListener(action -> openFile(file.path()));
        menu.add(open);
        if (file.path().getParent() != null) {
            JMenuItem openFolder = new JMenuItem("Open containing folder");
            openFolder.addActionListener(action -> openFile(file.path().getParent()));
            menu.add(openFolder);
        }
        JMenuItem copyPath = new JMenuItem("Copy full path");
        copyPath.addActionListener(action -> copyPath(file.path()));
        menu.add(copyPath);
        JMenuItem properties = new JMenuItem("Properties");
        properties.addActionListener(action -> showProperties(file));
        menu.add(properties);
        if (!appState.isProtectedFromDeletion(file.path())) {
            menu.addSeparator();
            JMenuItem delete = new JMenuItem("Move to Recycle Bin");
            delete.addActionListener(action -> deleteFile(file, model));
            menu.add(delete);
        }
        menu.show(table, event.getX(), event.getY());
    }

    private void openSelectedFile(JTable table, DefaultTableModel model) {
        AppState.IndexedFile file = selectedFile(table, model);
        if (file != null) {
            openFile(file.path());
        }
    }

    private void openSelectedFolder(JTable table, DefaultTableModel model) {
        AppState.IndexedFile file = selectedFile(table, model);
        if (file != null && file.path().getParent() != null) {
            openFile(file.path().getParent());
        }
    }

    private void openFile(Path path) {
        try {
            if (!Desktop.isDesktopSupported()) {
                throw new IOException("Opening files and folders is not supported on this system.");
            }
            Desktop.getDesktop().open(path.toFile());
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to open location",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void copyPath(Path path) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(path.toString()), null);
        } catch (IllegalStateException | SecurityException | UnsupportedOperationException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to copy path",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showProperties(AppState.IndexedFile file) {
        JOptionPane.showMessageDialog(this,
                "File: " + file.path().getFileName() + "\n\nType: " + fileType(file.path())
                        + "\nCategory: " + file.category()
                        + "\nSize: " + DashboardPanel.formatSize(file.size())
                        + "\nModified: " + file.modified() + "\nLocation: " + file.path(),
                "File properties", JOptionPane.INFORMATION_MESSAGE);
    }

    private void deleteFile(AppState.IndexedFile file, DefaultTableModel model) {
        if (appState.isConfirmBeforeDelete()) {
            int choice = JOptionPane.showConfirmDialog(this,
                    "Move this file to the Recycle Bin?\n\n" + file.path(),
                    "Delete file", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                return;
            }
        }
        try {
            appState.moveIndexedPathToTrash(file.path());
            for (int row = 0; row < model.getRowCount(); row++) {
                if (model.getValueAt(row, 4) == file) {
                    model.removeRow(row);
                    break;
                }
            }
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to delete file",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private String fileType(Path path) {
        Path name = path.getFileName();
        String filename = name == null ? "" : name.toString();
        int dot = filename.lastIndexOf('.');
        return dot < 0 || dot == filename.length() - 1
                ? "No extension" : "." + filename.substring(dot + 1).toUpperCase(Locale.ROOT);
    }

    private void refresh() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            tableModel.setRowCount(0);
            Map<String, Long> sizes = appState.getCategorySizes();
            for (Map.Entry<String, Long> entry : sizes.entrySet()) {
                long count = appState.getIndexedFiles().stream()
                        .filter(file -> file.category().equals(entry.getKey()))
                        .count();
                tableModel.addRow(new Object[]{entry.getKey(), count,
                        DashboardPanel.formatSize(entry.getValue())});
            }
            if (sizes.isEmpty()) {
                tableModel.addRow(new Object[]{"No categories", 0, "0 B"});
            }
        });
    }
}
