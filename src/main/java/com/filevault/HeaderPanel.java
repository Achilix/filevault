package com.filevault;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class HeaderPanel extends JPanel {
    private final AppState appState;
    private final JLabel status = new JLabel();

    public HeaderPanel(JLabel pageTitle, AppState appState) {
        this.appState = appState;
        setLayout(new BorderLayout());
        setBackground(new Color(24, 25, 30));
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(52, 55, 64)),
                BorderFactory.createEmptyBorder(18, 30, 18, 30)));

        pageTitle.setFont(AppStyle.font(Font.BOLD, 22));
        pageTitle.setForeground(Color.WHITE);
        add(pageTitle, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        status.setFont(AppStyle.font(Font.PLAIN, 12));
        actions.add(status);
        add(actions, BorderLayout.EAST);

        appState.addListener(this::refreshStatus);
        refreshStatus();
    }

    private void refreshStatus() {
        SwingUtilities.invokeLater(() -> {
            if (appState.isIndexing()) {
                status.setText(appState.getIndexedFiles().isEmpty()
                        ? "●  Scanning drives..." : "●  Refreshing cached index...");
                status.setForeground(new Color(255, 190, 92));
            } else if (appState.getIndexedFiles().isEmpty()) {
                status.setText("●  No large files found");
                status.setForeground(new Color(174, 180, 193));
            } else {
                status.setText("●  Indexed " + appState.getIndexedFiles().size() + " large files");
                status.setForeground(new Color(101, 202, 143));
            }
        });
    }
}
