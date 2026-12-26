package dev.jebol.ios;

import dev.jebol.domain.host.MidiDevice;
import dev.jebol.domain.host.MidiDevices;
import dev.jebol.domain.host.MidiRoute;

import java.util.ArrayList;
import java.util.List;

final class IosMidiDevices implements MidiDevices {

    private static final int UNLISTED_DEVICE = 3;
    private static final int NO_DEVICE = 0;
    private static final String INPUT = "in";
    private static final String OUTPUT = "out";

    private final NativeQuestions questions;
    private final MidiHub hub;
    private final Runnable hearArrivals;

    IosMidiDevices(NativeQuestions questions, MidiHub hub, Runnable hearArrivals) {
        this.questions = questions;
        this.hub = hub;
        this.hearArrivals = hearArrivals;
    }

    @Override
    public List<String> inputs() {
        return list(INPUT);
    }

    @Override
    public List<String> outputs() {
        return list(OUTPUT);
    }

    @Override
    public Connection connect(MidiRoute route) {
        int connection = hub.startConnection();
        try {
            askHost(NativeQuestions.MIDI_OPEN, String.join("\n", String.valueOf(connection),
                    String.valueOf(route.input().map(MidiDevice::position).orElse(NO_DEVICE)),
                    String.valueOf(route.output().map(MidiDevice::position).orElse(NO_DEVICE))));
        } catch (RuntimeException refused) {
            hub.endConnection(connection);
            throw refused;
        }
        return new IosConnection(connection);
    }

    private List<String> list(String direction) {
        String answer = questions.ask(NativeQuestions.MIDI_LIST, "")
                .map(this::requireGiven).map(NativeQuestions.Answer::text).orElse("");
        List<String> names = new ArrayList<>();
        for (String line : answer.split("\n")) {
            String[] fields = line.split("\t", 2);
            if (fields.length == 2 && fields[0].equals(direction)) {
                names.add(fields[1]);
            }
        }
        return names;
    }

    private void askHost(int kind, String question) {
        requireGiven(questions.ask(kind, question).orElseThrow(() ->
                new Refused(UNLISTED_DEVICE, "no app is on screen to reach MIDI through")));
    }

    private NativeQuestions.Answer requireGiven(NativeQuestions.Answer answer) {
        return switch (answer.status()) {
            case GIVEN -> answer;
            case NOTHING -> throw new Declined("the user did not allow MIDI");
            case REFUSED -> throw new Refused(UNLISTED_DEVICE, answer.text());
            case TIMED_OUT -> throw new Refused(UNLISTED_DEVICE, "MIDI did not answer in time");
        };
    }

    private final class IosConnection implements Connection {

        private final int number;

        private IosConnection(int number) {
            this.number = number;
        }

        @Override
        public byte[] arrivedSinceLastRead() {
            hearArrivals.run();
            return hub.takeArrived(number);
        }

        @Override
        public void send(byte[] message) {
            askHost(NativeQuestions.MIDI_SEND, number + "\n" + MidiHub.Hexadecimal.spell(message));
        }

        @Override
        public void close() {
            if (hub.endConnection(number)) {
                questions.ask(NativeQuestions.MIDI_CLOSE, String.valueOf(number));
            }
        }
    }
}
