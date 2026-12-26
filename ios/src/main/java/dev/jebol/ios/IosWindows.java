package dev.jebol.ios;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.WindowPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

final class IosWindows implements WindowPort {

    private static final Pattern URL_WITH_SCHEME = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]*:.*");
    private static final String NO_SERVICE = "no-service";

    private final NativeQuestions questions;
    private final FilePort files;

    IosWindows(NativeQuestions questions, FilePort files) {
        this.questions = questions;
        this.files = files;
    }

    @Override
    public boolean browse(String target) {
        String shown = URL_WITH_SCHEME.matcher(target).matches() ? target : findWholePath(target);
        return askHost(NativeQuestions.BROWSE, shown).status() == NativeQuestions.Status.GIVEN;
    }

    @Override
    public List<String> chooseFiles(boolean forSaving, boolean allowingMany, Optional<String> suggestedName,
            Optional<String> title, List<String> filterPairs) {
        List<String> lines = new ArrayList<>(List.of(forSaving ? "save" : "open", allowingMany ? "many" : "one",
                suggestedName.map(IosWindows::lastName).orElse(""), title.orElse("")));
        lines.addAll(filterPairs);
        NativeQuestions.Answer answer = askHost(NativeQuestions.FILES, String.join("\n", lines));
        if (answer.status() != NativeQuestions.Status.GIVEN || answer.text().isEmpty()) {
            return List.of();
        }
        List<String> chosen = List.of(answer.text().split("\n"));
        return allowingMany ? chosen : chosen.subList(0, 1);
    }

    @Override
    public Optional<String> chooseDirectory(Optional<String> startingAt, Optional<String> title) {
        NativeQuestions.Answer answer = askHost(NativeQuestions.FOLDER, title.orElse(""));
        return answer.status() == NativeQuestions.Status.GIVEN && !answer.text().isEmpty()
                ? Optional.of(answer.text())
                : Optional.empty();
    }

    @Override
    public Optional<int[]> chooseColour(Optional<int[]> suggested) {
        String asked = suggested.map(IosWindows::spellColour).orElse("");
        NativeQuestions.Answer answer = askHost(NativeQuestions.COLOUR, asked);
        return answer.status() == NativeQuestions.Status.GIVEN ? Optional.of(readColour(answer.text())) : Optional.empty();
    }

    @Override
    public Optional<String> askForPassword() {
        NativeQuestions.Answer answer = askHost(NativeQuestions.PASSWORD, "");
        return answer.status() == NativeQuestions.Status.GIVEN ? Optional.of(answer.text()) : Optional.empty();
    }

    @Override
    public boolean hasOwnPasswordDialog() {
        return true;
    }

    private String findWholePath(String target) {
        if (!files.exists(target)) {
            throw new Denied("cannot-open", "there is no " + target + " to open");
        }
        return files.hostPath(target);
    }

    private static String lastName(String path) {
        String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }

    private NativeQuestions.Answer askHost(int kind, String question) {
        NativeQuestions.Answer answer = questions.ask(kind, question)
                .orElseThrow(() -> new Denied(NO_SERVICE, "no app is on screen to show a window on"));
        if (answer.status() == NativeQuestions.Status.REFUSED) {
            throw new Denied(NO_SERVICE, answer.text());
        }
        return answer;
    }

    private static String spellColour(int[] colour) {
        return colour[0] + " " + colour[1] + " " + colour[2];
    }

    private static int[] readColour(String spelt) {
        String[] parts = spelt.trim().split(" ");
        if (parts.length != 3) {
            throw new Denied(NO_SERVICE, "the host's colour could not be read: " + spelt);
        }
        int[] colour = new int[3];
        for (int at = 0; at < 3; at++) {
            colour[at] = Integer.parseInt(parts[at]);
        }
        return colour;
    }
}
