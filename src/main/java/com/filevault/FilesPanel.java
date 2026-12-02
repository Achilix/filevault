package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import java.awt.Toolkit;
import java.awt.event.MouseEvent;
import java.awt.event.MouseAdapter;
import java.nio.file.Path;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

public class FilesPanel extends JPanel {
    private final AppState appState;
    private final DefaultMutableTreeNode treeRoot = new DefaultMutableTreeNode("This PC");
    private final DefaultTreeModel treeModel = new DefaultTreeModel(treeRoot);
    private final JTree tree = new JTree(treeModel) {
        @Override
        public String getToolTipText(MouseEvent event) {
            TreePath path = getPathForLocation(event.getX(), event.getY());
            if (path == null) {
                return null;
            }
            Object value = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
            return value instanceof TreeItem item ? item.path().toString() : null;
        }
    };
    private final JTextField searchField = new JTextField();
    private final JLabel folderCount = new JLabel();
    private final JButton openSelected = new JButton("Open");
    private final JButton deleteSelected = new JButton("Delete");

    public FilesPanel() {
        this(new AppState());
    }

    public FilesPanel(AppState appState) {
        this.appState = appState;
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(27);
        tree.setToolTipText("");

        setLayout(new BorderLayout(0, 20));
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createEmptyBorder(22, 22, 24, 22));

        JPanel heading = new JPanel(new GridLayout(0, 1, 0, 8));
        heading.setOpaque(false);
        heading.add(DashboardPanel.label("Files by folder", 20, Font.BOLD, Color.WHITE));
        JPanel headingActions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        headingActions.setOpaque(false);
        JButton refresh = new JButton("Refresh");
        JButton addFolder = new JButton("+ Add folder");
        addFolder.setForeground(Color.WHITE);
        addFolder.setBackground(new Color(45, 93, 150));
        deleteSelected.setToolTipText("Move the selected file or folder to the Recycle Bin");
        openSelected.setEnabled(false);
        deleteSelected.setEnabled(false);
        headingActions.add(openSelected);
        headingActions.add(deleteSelected);
        headingActions.add(refresh);
        headingActions.add(addFolder);
        heading.add(headingActions);

        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        searchField.putClientProperty("JTextField.placeholderText", "Search files or folders");
        toolbar.add(searchField, BorderLayout.CENTER);
        folderCount.setForeground(new Color(142, 149, 164));
        toolbar.add(folderCount, BorderLayout.EAST);

        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(toolbar, BorderLayout.NORTH);
        center.add(new JScrollPane(tree), BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);

        addFolder.addActionListener(event -> addFolder());
        refresh.addActionListener(event -> refreshIndex());
        openSelected.addActionListener(event -> openSelectedItem());
        deleteSelected.addActionListener(event -> deleteSelectedFile());
        searchField.getDocument().addDocumentListener(new SimpleDocumentListener(this::refreshTable));
        tree.addTreeSelectionListener(event -> updateActionButtons());
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && javax.swing.SwingUtilities.isLeftMouseButton(event)) {
                    TreePath path = tree.getPathForLocation(event.getX(), event.getY());
                    if (path != null) {
                        Object value = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
                        if (value instanceof TreeItem item) {
                            openItem(item);
                        }
                    }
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
        appState.addListener(this::refreshTable);
        refreshIndex();
    }

    private TreeItem selectedItem() {
        TreePath selection = tree.getSelectionPath();
        if (selection == null) {
            return null;
        }
        Object value = ((DefaultMutableTreeNode) selection.getLastPathComponent()).getUserObject();
        return value instanceof TreeItem item ? item : null;
    }

    private void updateActionButtons() {
        TreeItem item = selectedItem();
        openSelected.setEnabled(item != null);
        deleteSelected.setEnabled(item != null && !appState.isProtectedFromDeletion(item.path()));
    }

    private void openSelectedItem() {
        openItem(selectedItem());
    }

    private void openItem(TreeItem item) {
        if (item != null) {
            openPath(item.path());
        }
    }

    private void openPath(Path path) {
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

    private void deleteSelectedFile() {
        TreeItem item = selectedItem();
        if (item == null || appState.isProtectedFromDeletion(item.path())) {
            return;
        }
        if (appState.isConfirmBeforeDelete()) {
            String prompt = item.directory()
                    ? "Move this folder and all its contents to the Recycle Bin?\n\n" + item.path()
                    : "Move this file to the Recycle Bin?\n\n" + item.path();
            int choice = JOptionPane.showConfirmDialog(this, prompt,
                    item.directory() ? "Delete folder" : "Delete file",
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                return;
            }
        }
        try {
            appState.moveIndexedPathToTrash(item.path());
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to delete file",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showContextMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        TreePath hit = tree.getPathForLocation(event.getX(), event.getY());
        if (hit == null) {
            return;
        }
        tree.setSelectionPath(hit);
        TreeItem item = selectedItem();
        if (item == null) {
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem(item.directory() ? "Open in File Manager" : "Open file");
        open.addActionListener(action -> openItem(item));
        menu.add(open);
        if (item.path().getParent() != null) {
            JMenuItem showParent = new JMenuItem("Open containing folder");
            showParent.addActionListener(action -> openPath(item.path().getParent()));
            menu.add(showParent);
        }
        menu.add(new JMenuItem(new javax.swing.AbstractAction("Copy full path") {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent action) {
                copyPath(item.path());
            }
        }));
        menu.add(new JMenuItem(new javax.swing.AbstractAction("Properties") {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent action) {
                showProperties(item);
            }
        }));
        if (!appState.isProtectedFromDeletion(item.path())) {
            menu.addSeparator();
            JMenuItem delete = new JMenuItem(item.directory() ? "Delete folder" : "Delete file");
            delete.addActionListener(action -> deleteSelectedFile());
            menu.add(delete);
        }
        menu.show(tree, event.getX(), event.getY());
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

    private void showProperties(TreeItem item) {
        String type = item.directory() ? "Folder" : "File";
        String contents = item.directory()
                ? "\nIndexed files (>= 1 MB): " + item.fileCount()
                        + "\nIndexed size: " + DashboardPanel.formatSize(item.size())
                : "\nSize: " + DashboardPanel.formatSize(item.size());
        JOptionPane.showMessageDialog(this,
                type + ": " + item.name() + "\n\nLocation: " + item.path() + contents,
                "Properties", JOptionPane.INFORMATION_MESSAGE);
    }

    private void addFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose a folder to index");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                appState.addRoot(chooser.getSelectedFile().toPath());
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Unable to add folder",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void refreshIndex() {
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override protected Void doInBackground() {
                appState.refreshIndex();
                return null;
            }
        };
        worker.execute();
    }

    private void refreshTable() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            treeRoot.removeAllChildren();
            String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
            Map<Path, DefaultMutableTreeNode> directories = new LinkedHashMap<>();
            List<AppState.IndexedFile> files = new ArrayList<>(appState.getIndexedFiles());
            files.sort(Comparator.comparing(file -> file.path().toString(), String.CASE_INSENSITIVE_ORDER));
            for (AppState.IndexedFile file : files) {
                if (!query.isEmpty() && !file.path().toString().toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                addFileToTree(file, directories);
            }
            sortTree(treeRoot);
            treeModel.reload();
            expandDriveRoots();
            folderCount.setText(appState.isIndexing()
                    ? "Indexing " + appState.getRoots().size() + " drives..."
                    : appState.getIndexedFiles().isEmpty() ? "No files >= 1 MB found"
                    : appState.getIndexedFiles().size() + " files >= 1 MB in folder tree");
            if (treeRoot.getChildCount() == 0) {
                treeRoot.add(new DefaultMutableTreeNode(appState.isIndexing()
                        ? "Scanning drives..." : "No files >= 1 MB found"));
                treeModel.reload();
            }
        });
    }

    private void addFileToTree(AppState.IndexedFile file,
                               Map<Path, DefaultMutableTreeNode> directories) {
        Path drive = file.path().getRoot();
        if (drive == null) {
            return;
        }
        DefaultMutableTreeNode driveNode = directories.computeIfAbsent(drive, path -> {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(
                    new TreeItem(path, true));
            treeRoot.add(node);
            return node;
        });

        List<Path> ancestors = new ArrayList<>();
        for (Path parent = file.path().getParent(); parent != null && !parent.equals(drive);
             parent = parent.getParent()) {
            ancestors.add(parent);
        }
        Collections.reverse(ancestors);

        DefaultMutableTreeNode parentNode = driveNode;
        for (Path directory : ancestors) {
            DefaultMutableTreeNode currentParent = parentNode;
            parentNode = directories.computeIfAbsent(directory, path -> {
                DefaultMutableTreeNode node = new DefaultMutableTreeNode(new TreeItem(path, true));
                currentParent.add(node);
                return node;
            });
        }
        parentNode.add(new DefaultMutableTreeNode(new TreeItem(file.path(), false, file.size())));
        for (DefaultMutableTreeNode node = parentNode; node != treeRoot;
             node = (DefaultMutableTreeNode) node.getParent()) {
            ((TreeItem) node.getUserObject()).include(file.size());
        }
    }

    private void sortTree(DefaultMutableTreeNode parent) {
        List<DefaultMutableTreeNode> children = new ArrayList<>();
        for (var nodes = parent.children(); nodes.hasMoreElements();) {
            children.add((DefaultMutableTreeNode) nodes.nextElement());
        }
        children.sort((left, right) -> {
            TreeItem a = (TreeItem) left.getUserObject();
            TreeItem b = (TreeItem) right.getUserObject();
            if (a.directory() != b.directory()) {
                return a.directory() ? -1 : 1;
            }
            return a.name().compareToIgnoreCase(b.name());
        });
        parent.removeAllChildren();
        for (DefaultMutableTreeNode child : children) {
            parent.add(child);
            sortTree(child);
        }
    }

    private void expandDriveRoots() {
        for (int i = 0; i < treeRoot.getChildCount(); i++) {
            DefaultMutableTreeNode drive = (DefaultMutableTreeNode) treeRoot.getChildAt(i);
            tree.expandPath(new TreePath(drive.getPath()));
        }
    }

    private static final class TreeItem {
        private final Path path;
        private final boolean directory;
        private long size;
        private long fileCount;

        TreeItem(Path path, boolean directory) {
            this(path, directory, 0);
        }

        TreeItem(Path path, boolean directory, long size) {
            this.path = path;
            this.directory = directory;
            this.size = size;
            this.fileCount = directory ? 0 : 1;
        }

        Path path() { return path; }
        boolean directory() { return directory; }
        long size() { return size; }
        long fileCount() { return fileCount; }
        String name() {
            Path fileName = path.getFileName();
            return fileName == null ? path.toString() : fileName.toString();
        }
        void include(long fileSize) {
            size += fileSize;
            fileCount++;
        }

        @Override
        public String toString() {
            return directory
                    ? name() + "  (" + fileCount + " large files, " + DashboardPanel.formatSize(size) + ")"
                    : name() + "  —  " + DashboardPanel.formatSize(size);
        }
    }

    private static class SimpleDocumentListener implements DocumentListener {
        private final Runnable change;

        SimpleDocumentListener(Runnable change) {
            this.change = change;
        }

        @Override public void insertUpdate(DocumentEvent event) { change.run(); }
        @Override public void removeUpdate(DocumentEvent event) { change.run(); }
        @Override public void changedUpdate(DocumentEvent event) { change.run(); }
    }
}
