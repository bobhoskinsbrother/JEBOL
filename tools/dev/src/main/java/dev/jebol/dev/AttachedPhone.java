package dev.jebol.dev;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record AttachedPhone(String serial, String model) {

    private static final String LIST_STARTS = "List of devices attached";
    private static final String READY = "device";
    private static final String NOT_ALLOWED = "unauthorized";
    private static final String MODEL = "model:";
    private static final String DETAIL = ":";

    private record Listing(String serial, String state, String model) {

        static Listing parse(String line) {
            List<String> words = List.of(line.strip().split("\\s+"));
            List<String> details = words.stream().skip(1).dropWhile(word -> !word.contains(DETAIL)).toList();
            String state = words.stream().skip(1).takeWhile(word -> !word.contains(DETAIL))
                    .collect(Collectors.joining(" "));
            String model = details.stream().filter(detail -> detail.startsWith(MODEL)).findFirst()
                    .map(detail -> detail.substring(MODEL.length()).replace('_', ' ')).orElse("");
            return new Listing(words.getFirst(), state, model);
        }

        AttachedPhone requireReady() {
            if (state.equals(READY)) {
                return new AttachedPhone(serial, model);
            }
            throw new IllegalArgumentException(state.equals(NOT_ALLOWED)
                    ? serial + " has not allowed this computer yet: accept the prompt on it, then run this again"
                    : serial + " cannot be used: adb says it is " + state);
        }

        String describe() {
            return serial + " (" + (state.equals(READY) ? model : state) + ")";
        }
    }

    String describe() {
        return serial + " (" + model + ")";
    }

    static AttachedPhone choose(String listed, Optional<String> named) {
        List<Listing> attached = parse(listed).toList();
        if (attached.isEmpty()) {
            throw new IllegalArgumentException(
                    "no phone is attached: plug one in with USB debugging on, or start an emulator");
        }
        if (named.isPresent()) {
            return attached.stream().filter(phone -> phone.serial().equals(named.get())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            named.get() + " is not attached; attached: " + describe(attached)))
                    .requireReady();
        }
        if (attached.size() > 1) {
            throw new IllegalArgumentException("more than one phone is attached: " + describe(attached)
                    + "; say which with " + DevCommand.DEVICE_SWITCH + " and its serial number");
        }
        return attached.getFirst().requireReady();
    }

    private static Stream<Listing> parse(String listed) {
        return listed.lines()
                .dropWhile(line -> !line.startsWith(LIST_STARTS)).skip(1)
                .filter(Predicate.not(String::isBlank))
                .map(Listing::parse);
    }

    private static String describe(List<Listing> attached) {
        return attached.stream().map(Listing::describe).collect(Collectors.joining(", "));
    }
}
