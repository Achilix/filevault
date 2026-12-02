package com.filevault;

import java.awt.AWTException;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

final class AppTray {
    private static final Logger LOGGER = Logger.getLogger(AppTray.class.getName());

    private AppTray() {}

    static boolean install(JFrame frame) {
        if (!SystemTray.isSupported()) {
            return false;
        }

        PopupMenu menu = new PopupMenu();
        MenuItem open = new MenuItem("Open FileVault");
        MenuItem exit = new MenuItem("Exit");
        menu.add(open);
        menu.addSeparator();
        menu.add(exit);

        TrayIcon trayIcon = new TrayIcon(AppLogo.image(), "FileVault", menu);
        trayIcon.setImageAutoSize(true);
        open.addActionListener(event -> showFrame(frame));
        trayIcon.addActionListener(event -> showFrame(frame));
        exit.addActionListener(event -> {
            SystemTray.getSystemTray().remove(trayIcon);
            frame.dispose();
            System.exit(0);
        });

        try {
            SystemTray.getSystemTray().add(trayIcon);
        } catch (AWTException | SecurityException ex) {
            LOGGER.log(Level.WARNING, "Could not add FileVault to the system tray.", ex);
            return false;
        }

        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                frame.setVisible(false);
            }
        });
        return true;
    }

    private static void showFrame(JFrame frame) {
        SwingUtilities.invokeLater(() -> {
            frame.setVisible(true);
            frame.setExtendedState(JFrame.NORMAL);
            frame.toFront();
            frame.requestFocus();
        });
    }
}
