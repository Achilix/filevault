package com.filevault;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.Icon;

final class AppIcon implements Icon {
    enum Kind { DASHBOARD, FILES, APPS, CATEGORIES, DUPLICATES, BACKUP, SETTINGS, APPLICATION }

    private static final int SIZE = 18;
    private final Kind kind;

    AppIcon(Kind kind) {
        this.kind = kind;
    }

    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(component.getForeground());
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        switch (kind) {
            case DASHBOARD -> drawDashboard(g);
            case FILES -> drawFolder(g);
            case APPS, APPLICATION -> drawApps(g);
            case CATEGORIES -> drawCategories(g);
            case DUPLICATES -> drawDuplicates(g);
            case BACKUP -> drawBackup(g);
            case SETTINGS -> drawSettings(g);
        }
        g.dispose();
    }

    private void drawDashboard(Graphics2D g) {
        g.drawRoundRect(2, 2, 5, 5, 1, 1);
        g.drawRoundRect(11, 2, 5, 5, 1, 1);
        g.drawRoundRect(2, 11, 5, 5, 1, 1);
        g.drawRoundRect(11, 11, 5, 5, 1, 1);
    }

    private void drawFolder(Graphics2D g) {
        Path2D path = new Path2D.Float();
        path.moveTo(1.5, 5);
        path.lineTo(7, 5);
        path.lineTo(8.5, 7);
        path.lineTo(16.5, 7);
        path.quadTo(17, 7, 17, 7.7);
        path.lineTo(15.7, 15);
        path.quadTo(15.5, 16, 14.5, 16);
        path.lineTo(2.5, 16);
        path.quadTo(1.5, 16, 1.5, 15);
        path.closePath();
        g.draw(path);
    }

    private void drawApps(Graphics2D g) {
        g.drawRoundRect(2, 2, 14, 14, 3, 3);
        g.drawLine(2, 6, 16, 6);
        g.fill(new Ellipse2D.Float(4, 3.5f, 1, 1));
        g.fill(new Ellipse2D.Float(6.5f, 3.5f, 1, 1));
        g.drawRoundRect(5, 9, 3, 3, 1, 1);
        g.drawRoundRect(10, 9, 3, 3, 1, 1);
    }

    private void drawCategories(Graphics2D g) {
        for (int row = 0; row < 3; row++) {
            int y = 3 + row * 5;
            g.drawRoundRect(2, y, 3, 3, 1, 1);
            g.drawLine(8, y + 1, 16, y + 1);
            g.drawLine(8, y + 3, 14, y + 3);
        }
    }

    private void drawDuplicates(Graphics2D g) {
        g.drawRoundRect(2, 5, 9, 10, 2, 2);
        g.drawRoundRect(7, 2, 9, 10, 2, 2);
    }

    private void drawBackup(Graphics2D g) {
        g.drawLine(9, 2, 9, 11);
        g.drawLine(6, 6, 9, 3);
        g.drawLine(12, 6, 9, 3);
        g.drawLine(3, 11, 3, 15);
        g.drawLine(15, 11, 15, 15);
        g.drawLine(3, 15, 15, 15);
    }

    private void drawSettings(Graphics2D g) {
        g.draw(new Ellipse2D.Float(5, 5, 8, 8));
        g.draw(new Ellipse2D.Float(8, 8, 2, 2));
        for (int angle = 0; angle < 8; angle++) {
            double radians = Math.PI * angle / 4;
            int x1 = (int) Math.round(9 + Math.cos(radians) * 5);
            int y1 = (int) Math.round(9 + Math.sin(radians) * 5);
            int x2 = (int) Math.round(9 + Math.cos(radians) * 7);
            int y2 = (int) Math.round(9 + Math.sin(radians) * 7);
            g.drawLine(x1, y1, x2, y2);
        }
    }

    @Override public int getIconWidth() { return SIZE; }
    @Override public int getIconHeight() { return SIZE; }
}
