package com.filevault;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

final class AppLogo {
    private static final String RESOURCE_PATH = "/com/filevault/filevault-logo.png";
    private static final BufferedImage IMAGE = loadImage();

    private AppLogo() {}

    static Image image() {
        return IMAGE;
    }

    static ImageIcon icon(int size) {
        return new ImageIcon(IMAGE.getScaledInstance(size, size, Image.SCALE_SMOOTH));
    }

    private static BufferedImage loadImage() {
        try (InputStream input = AppLogo.class.getResourceAsStream(RESOURCE_PATH)) {
            if (input == null) {
                throw new IllegalStateException("Missing app logo resource: " + RESOURCE_PATH);
            }
            BufferedImage image = ImageIO.read(input);
            if (image == null) {
                throw new IllegalStateException("Could not decode app logo resource: " + RESOURCE_PATH);
            }
            return image;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not load app logo resource: " + RESOURCE_PATH, ex);
        }
    }
}
