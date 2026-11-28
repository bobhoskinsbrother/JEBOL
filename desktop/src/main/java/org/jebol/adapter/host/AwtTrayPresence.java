package org.jebol.adapter.host;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import javax.imageio.ImageIO;

public final class AwtTrayPresence implements TrayPresence {

    private static final int BLANK_SIZE = 16;

    private final String identity;
    private final Optional<Path> icon;
    private Optional<TrayIcon> shown = Optional.empty();

    public AwtTrayPresence(String identity, Optional<Path> icon) {
        this.identity = identity;
        this.icon = icon;
    }

    @Override
    public synchronized void show(String purpose) {
        if (GraphicsEnvironment.isHeadless() || !SystemTray.isSupported()) {
            return;
        }
        hide();
        TrayIcon tray = new TrayIcon(readIcon(), identity + ": " + purpose);
        tray.setImageAutoSize(true);
        try {
            SystemTray.getSystemTray().add(tray);
            shown = Optional.of(tray);
        } catch (AWTException noTray) {
            shown = Optional.empty();
        }
    }

    @Override
    public synchronized void hide() {
        shown.ifPresent(tray -> SystemTray.getSystemTray().remove(tray));
        shown = Optional.empty();
    }

    private Image readIcon() {
        return icon.flatMap(AwtTrayPresence::read)
                .orElseGet(() -> new BufferedImage(BLANK_SIZE, BLANK_SIZE, BufferedImage.TYPE_INT_ARGB));
    }

    private static Optional<Image> read(Path path) {
        try {
            return Optional.ofNullable(ImageIO.read(path.toFile()));
        } catch (IOException unread) {
            return Optional.empty();
        }
    }
}
