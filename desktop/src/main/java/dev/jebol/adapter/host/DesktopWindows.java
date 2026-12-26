package dev.jebol.adapter.host;

import dev.jebol.domain.host.WindowPort;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static java.awt.Desktop.Action.*;


public final class DesktopWindows implements WindowPort {

    public static DesktopWindows onThisMachine() {
        return new DesktopWindows();
    }

    @Override
    public boolean browse(String target) {
        checkIsNotHeadless();
        if (!Desktop.isDesktopSupported() || isDesktopBrowseNotSupported()) {
            throw new Denied("no-service", "this machine has no browser to open");
        }
        try {
            URI uri = target.startsWith("/") || target.startsWith("./")
                    ? new File(target).toURI()
                    : new URI(target);
            Desktop.getDesktop().browse(uri);
            return true;
        } catch (URISyntaxException malformed) {
            throw new Denied("invalid-arg", target + " is not something a browser can open");
        } catch (IOException refused) {
            throw new Denied("cannot-open", "the browser would not open " + target);
        }
    }

    private static boolean isDesktopBrowseNotSupported() {
        return !Desktop.getDesktop().isSupported(BROWSE);
    }

    @Override
    public List<String> chooseFiles(
            boolean forSaving, boolean allowingMany,
            Optional<String> suggestedName, Optional<String> title,
            List<String> filterPairs) {

        checkIsNotHeadless();
        JFileChooser chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(allowingMany);
        title.ifPresent(chooser::setDialogTitle);
        suggestedName.ifPresent(name -> chooser.setSelectedFile(new File(name)));
        addEachFilter(filterPairs, chooser);

        int chose = forSaving ? chooser.showSaveDialog(null) : chooser.showOpenDialog(null);
        if (chose != JFileChooser.APPROVE_OPTION) {
            return List.of();
        }
        if (!allowingMany) {
            return List.of(chooser.getSelectedFile().getPath());
        }
        List<String> chosenFilesPaths = new ArrayList<>();
        Arrays.stream(chooser.getSelectedFiles()).forEach(file -> chosenFilesPaths.add(file.getPath()));
        return chosenFilesPaths;
    }

    private static void addEachFilter(List<String> filterPairs, JFileChooser chooser) {
        for (int at = 0; at + 1 < filterPairs.size(); at += 2) {
            String name = filterPairs.get(at);
            String pattern = filterPairs.get(at + 1);
            if (pattern.startsWith("*.")) {
                chooser.addChoosableFileFilter(
                        new javax.swing.filechooser.FileNameExtensionFilter(
                                name, pattern.substring(2)));
            }
        }
    }

    @Override
    public Optional<String> chooseDirectory(Optional<String> startingAt, Optional<String> title) {
        checkIsNotHeadless();
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        title.ifPresent(chooser::setDialogTitle);
        startingAt.ifPresent(where -> chooser.setCurrentDirectory(new File(where)));
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
            return Optional.empty();
        }
        String chosen = chooser.getSelectedFile().getPath();
        return Optional.of(chosen.endsWith("/") ? chosen : chosen + "/");
    }

    @Override
    public Optional<int[]> chooseColour(Optional<int[]> suggested) {
        checkIsNotHeadless();
        Color start = suggested
                .filter(octets -> octets.length >= 3)
                .map(octets -> new Color(octets[0], octets[1], octets[2]))
                .orElse(Color.WHITE);
        Color chosen = JColorChooser.showDialog(null, "Choose a colour", start);
        return chosen == null
                ? Optional.empty()
                : Optional.of(new int[] {
                        chosen.getRed(), chosen.getGreen(), chosen.getBlue()});
    }

    @Override
    public Optional<String> askForPassword() {
        checkIsNotHeadless();
        JPasswordField passwordField = new JPasswordField();
        int chose = JOptionPane.showConfirmDialog(
                null, passwordField, "Password",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (chose != JOptionPane.OK_OPTION) {
            return Optional.empty();
        }
        char[] typed = passwordField.getPassword();
        String secret = new String(typed);
        Arrays.fill(typed, '\0');
        return Optional.of(secret);
    }

    public static void dismissDialogs() {
        if (!GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeLater(() -> Arrays.stream(Window.getWindows())
                    .filter(Dialog.class::isInstance)
                    .forEach(Window::dispose));
        }
    }

    private void checkIsNotHeadless() {
        if (GraphicsEnvironment.isHeadless()) {
            throw new Denied("no-service", "this machine has no screen to put a window on");
        }
    }
}
