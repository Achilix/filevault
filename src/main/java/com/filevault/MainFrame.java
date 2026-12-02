package com.filevault;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

public class MainFrame extends JFrame {
    private static final Color CONTENT_BACKGROUND = new Color(24, 25, 30);
    private static final String DASHBOARD = "dashboard";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentCards = new ResponsivePanel(cardLayout);
    private final JLabel pageTitle = new JLabel("Dashboard");
    private final Map<String, JButton> navigationButtons = new LinkedHashMap<>();
    private final AppState appState;

    public MainFrame() {
        this(new AppState());
    }

    public MainFrame(AppState appState) {
        this.appState = appState;
        setTitle("FileVault");
        setIconImage(AppLogo.image());
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(800, 580));
        setSize(1280, 800);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        SidebarPanel sidebar = new SidebarPanel(event -> showPage(event.getActionCommand()));
        add(sidebar, BorderLayout.WEST);
        add(createMainArea(), BorderLayout.CENTER);

        registerNavigationButtons(sidebar);
        showPage(DASHBOARD);
    }

    private JPanel createMainArea() {
        JPanel mainArea = new JPanel(new BorderLayout());
        mainArea.setBackground(CONTENT_BACKGROUND);
        mainArea.add(new HeaderPanel(pageTitle, appState), BorderLayout.NORTH);

        contentCards.setBackground(CONTENT_BACKGROUND);
        addPage(DASHBOARD, new DashboardPanel(appState));
        addPage("files", new FilesPanel(appState));
        addPage("apps", new AppsPanel(appState));
        addPage("categories", new CategoriesPanel(appState));
        addPage("duplicates", new DuplicatesPanel(appState));
        addPage("backup", new BackupPanel(appState));
        addPage("settings", new SettingsPanel(appState));

        JScrollPane scrollPane = new JScrollPane(contentCards);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        mainArea.add(scrollPane, BorderLayout.CENTER);
        return mainArea;
    }

    private void addPage(String key, JPanel panel) {
        contentCards.add(panel, key);
    }

    private void registerNavigationButtons(SidebarPanel sidebar) {
        navigationButtons.putAll(sidebar.getNavigationButtons());
    }

    private void showPage(String pageKey) {
        String title = navigationButtons.containsKey(pageKey)
                ? navigationButtons.get(pageKey).getText() : "Dashboard";
        pageTitle.setText(title);
        cardLayout.show(contentCards, pageKey);
        navigationButtons.forEach((key, button) -> {
            boolean active = key.equals(pageKey);
            button.setBackground(active ? new Color(45, 93, 150) : new Color(31, 33, 40));
            button.setForeground(active ? Color.WHITE : new Color(174, 180, 193));
        });
    }

    private static final class ResponsivePanel extends JPanel implements Scrollable {
        ResponsivePanel(CardLayout layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(16, orientation == SwingConstants.VERTICAL
                    ? visibleRect.height - 16 : visibleRect.width - 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
