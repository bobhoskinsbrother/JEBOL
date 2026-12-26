package dev.jebol.ios;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

final class NativeQuestions {

    static final int CLIPBOARD_READ = 1;
    static final int CLIPBOARD_WRITE = 2;
    static final int BROWSE = 3;
    static final int PASSWORD = 4;
    static final int COLOUR = 5;
    static final int FILES = 6;
    static final int FOLDER = 7;
    static final int NOTIFY = 8;
    static final int TAKE_BACK_NOTIFICATION = 9;
    static final int LOCATION_READ = 10;
    static final int LOCATION_WATCH = 11;
    static final int LOCATION_STOP = 12;
    static final int CAMERA_LIST = 13;
    static final int CAMERA_OPEN = 14;
    static final int CAMERA_STOP = 15;
    static final int MIDI_LIST = 16;
    static final int MIDI_OPEN = 17;
    static final int MIDI_SEND = 18;
    static final int MIDI_CLOSE = 19;

    enum Status {
        NOTHING,
        GIVEN,
        REFUSED,
        TIMED_OUT
    }

    record Answer(Status status, String text) {

        static Answer nothing() {
            return new Answer(Status.NOTHING, "");
        }
    }

    private final NativePause pause;

    NativeQuestions(NativePause pause) {
        this.pause = pause;
    }

    Optional<Answer> ask(int kind, String question) {
        int number = NativeBridge.ask(kind, question.getBytes(StandardCharsets.UTF_8));
        if (number < 0) {
            return Optional.empty();
        }
        return Optional.of(pause.awaitAnswer(number).map(NativeQuestions::readAnswer).orElseGet(Answer::nothing));
    }

    private static Answer readAnswer(byte[] answer) {
        if (answer.length == 0 || answer[0] < 0 || answer[0] >= Status.values().length) {
            return new Answer(Status.REFUSED, "the host's answer could not be read");
        }
        String text = new String(Arrays.copyOfRange(answer, 1, answer.length), StandardCharsets.UTF_8);
        return new Answer(Status.values()[answer[0]], text);
    }
}
