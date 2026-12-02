package com.filevault;

import com.formdev.flatlaf.FlatDarkLaf;
import java.util.Arrays;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class Main {
    public static void main(String[] args) {
        boolean background = Arrays.asList(args).contains("--background");
        FlatDarkLaf.setup();
        AppStyle.install();
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 8);

        AppState appState = new AppState();
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame(appState);
            boolean trayAvailable = AppTray.install(frame);
            if (!background || !trayAvailable) {
                frame.setVisible(true);
            }
        });
    }
}