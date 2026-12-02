package com.filevault;

import java.awt.Font;
import javax.swing.UIManager;

final class AppStyle {
    private static final String FONT_FAMILY = "Segoe UI";

    private AppStyle() {}

    static void install() {
        Font defaultFont = font(Font.PLAIN, 13);
        UIManager.put("defaultFont", defaultFont);
        UIManager.put("Button.font", defaultFont);
        UIManager.put("CheckBox.font", defaultFont);
        UIManager.put("ComboBox.font", defaultFont);
        UIManager.put("Label.font", defaultFont);
        UIManager.put("Table.font", defaultFont);
        UIManager.put("TableHeader.font", defaultFont);
        UIManager.put("TextField.font", defaultFont);
        UIManager.put("Tree.font", defaultFont);
    }

    static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }
}
