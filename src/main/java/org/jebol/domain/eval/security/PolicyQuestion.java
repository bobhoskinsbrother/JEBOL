package org.jebol.domain.eval.security;

import org.jebol.domain.host.ConsoleKey;
import org.jebol.domain.host.ConsolePort;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.Value;

import java.util.Locale;
import java.util.Optional;

final class PolicyQuestion {

    enum Answer {
        YES, ONCE, NO, QUIT
    }

    private static final String RED = "\u001B[91m";
    private static final String PLAIN = "\u001B[m";
    private static final String START_OF_LINE = "\r";
    private static final String CLEAR_LINE = "\u001B[K";
    private static final String CLEAR_LINE_ABOVE = "\u001B[1A\u001B[K";
    private static final int LINES_ABOVE_THE_PROMPT = 4;
    private static final int LONGEST_SUBJECT = 1_000;

    private final ConsolePort console;
    private final OutputPort output;

    PolicyQuestion(ConsolePort console, OutputPort output) {
        this.console = console;
        this.output = output;
    }

    Answer ask(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        Optional<String> named = subject.map(value -> " " + label(kind) + ":" + PLAIN + " " + describe(value));
        output.write("\n" + RED + "╔══ Security Request ════════════════════════════╴" + PLAIN + "\n"
                + RED + "╟── Action :" + PLAIN + " " + describeAction(kind, access, subject) + "\n"
                + named.map(line -> RED + "╟──" + line + "\n").orElse("")
                + RED + "║\n╚══ Allow?  " + PLAIN + "No / Yes / Once / Quit (default: no)");
        Answer answer = readAnswer();
        output.write(START_OF_LINE + CLEAR_LINE
                + CLEAR_LINE_ABOVE.repeat(LINES_ABOVE_THE_PROMPT + (named.isPresent() ? 1 : 0)));
        return answer;
    }

    private Answer readAnswer() {
        while (true) {
            Optional<ConsoleKey> key = console.readKey();
            if (key.isEmpty()) {
                return Answer.NO;
            }
            switch (Character.toLowerCase(key.get().character())) {
                case 'y' -> {
                    return Answer.YES;
                }
                case 'o' -> {
                    return Answer.ONCE;
                }
                case 'n', '\r', '\n' -> {
                    return Answer.NO;
                }
                case 'q', ConsoleKey.CTRL_C -> {
                    return Answer.QUIT;
                }
                default -> {
                    continue;
                }
            }
        }
    }

    private static String label(PolicyClass kind) {
        return switch (kind) {
            case FILE, EXTENSION -> "Path   ";
            case NET -> "Host   ";
            case CALL -> "Command";
            case BROWSE -> "URL    ";
            case SECURE -> "Policy ";
            default -> "Target ";
        };
    }

    private static String describeAction(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        return switch (kind) {
            case FILE -> access + (subject.filter(PolicyQuestion::isDirectory).isPresent() ? " directory" : " file");
            case EXTENSION -> "IMPORT a native extension";
            case NET -> "CONNECT";
            case ENVR -> access + " environment variable";
            case CALL -> "EXECUTE an external program";
            case BROWSE -> "BROWSE open";
            case SECURE -> "MODIFY security policy";
            case PROTECT -> access == PolicyAccess.READ ? "UNPROTECT" : "PROTECT";
            default -> access + " " + kind.name().toLowerCase(Locale.ROOT);
        };
    }

    private static boolean isDirectory(Value subject) {
        return subject instanceof FileValue file && file.text().endsWith("/");
    }

    private static String describe(Value subject) {
        String text = subject instanceof AnyStringValue written ? written.text() : Molder.mold(subject);
        String shown = text.length() > LONGEST_SUBJECT ? text.substring(0, LONGEST_SUBJECT) + "..." : text;
        return shown.replaceAll("\\p{Cntrl}|[\\x{80}-\\x{9F}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{2069}]", "?");
    }
}
