package org.jebol.adapter.host;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class ShellCommands {

    private static final String QUOTE = "\"";

    private ShellCommands() {
    }

    static List<String> asShellCommand(List<String> command, boolean throughShell, boolean onWindows) {
        if (!throughShell) {
            return onWindows ? WindowsArguments.write(readWords(command)) : command;
        }
        return onWindows ? wrapForCmd(command) : wrapForSh(command);
    }

    static Optional<String> findRefusal(List<String> command, boolean throughShell, boolean onWindows) {
        return throughShell || !onWindows ? Optional.empty() : WindowsArguments.findRefusal(readWords(command));
    }

    private static List<String> readWords(List<String> command) {
        if (command.size() == 1) {
            return WindowsWords.split(command.getFirst());
        }
        List<String> words = new ArrayList<>(command);
        for (int at = 1; at < words.size(); at++) {
            words.set(at, takeOffQuotes(words.get(at)));
        }
        return words;
    }

    private static String takeOffQuotes(String argument) {
        if (argument.length() < 2 || !argument.startsWith(QUOTE) || !argument.endsWith(QUOTE)) {
            return argument;
        }
        List<String> read = new ArrayList<>();
        return WindowsWords.readArgument(argument, 0, read) == argument.length() ? read.getFirst() : argument;
    }

    private static List<String> wrapForCmd(List<String> command) {
        return List.of("cmd.exe", "/C", QUOTE + String.join(" ", command) + QUOTE);
    }

    private static List<String> wrapForSh(List<String> command) {
        List<String> withShell = new ArrayList<>(List.of("/bin/sh", "-c"));
        withShell.addAll(command);
        return withShell;
    }
}
