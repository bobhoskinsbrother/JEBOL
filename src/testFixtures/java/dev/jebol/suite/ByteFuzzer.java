package dev.jebol.suite;

import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.application.WebExtensionProvider;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.Value;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.ServiceLoader;
import java.util.concurrent.TimeUnit;

public final class ByteFuzzer {

    private static final String SEED_FILES = "rebol3-source/src/tests/units/files";
    private static final int LARGEST_SEED = 200_000;
    private static final int MOST_CHANGES = 4;
    private static final int CASES_FOR_ONE_INTERPRETER = 2_000;
    private static final long SLOW_MILLISECONDS = 3_000;
    private static final long SPREADS_CASE_NUMBERS = 0x9E3779B97F4A7C15L;
    private static final long[] BOUNDARIES = {
            0, 1, -1, 0x7F, 0x80, 0xFF, 0x7FFF, 0x8000, 0xFFFF, 0x10000, 0x7FFFFFFF, 0x80000000L, 0xFFFFFFFFL,
            0x3FFFFFFF, 0x40000000, 0x7FFFFFF0, Long.MAX_VALUE, Long.MIN_VALUE};

    private final Target target;
    private final Path found;
    private Interpreter interpreter;
    private int casesSinceMade;
    private long outOfMemory;

    private record Target(String name, String expression, List<byte[]> seeds) {
    }

    private ByteFuzzer(Target target, Path found) {
        this.target = target;
        this.found = found;
    }

    static void main(String[] argued) throws IOException {
        Path listed = Paths.get(argued[0]).toAbsolutePath();
        long from = Long.parseLong(argued[2]);
        long cases = Long.parseLong(argued[3]);
        Path found = Files.createDirectories(Paths.get(argued[4]));
        new ByteFuzzer(readTarget(listed, argued[1]), found).run(from, cases);
        System.exit(0);
    }

    private static Target readTarget(Path listed, String wanted) throws IOException {
        Path repository = listed.getParent().getParent();
        for (String line : Files.readAllLines(listed)) {
            String[] columns = line.split("\t+");
            if (columns.length == 3 && columns[0].equals(wanted)) {
                return new Target(wanted, columns[1], columns[2].startsWith("[")
                        ? makeSeeds(columns[2])
                        : readSeeds(columns[2], repository));
            }
        }
        throw new IllegalArgumentException("no target called " + wanted + " in " + listed);
    }

    private static List<byte[]> makeSeeds(String expressions) {
        Interpreter maker = makeInterpreter();
        String source = "reduce " + expressions;
        maker.defineNewWordsIn(source);
        ScriptOutcome made = maker.run(source);
        if (!made.succeeded()) {
            throw new IllegalArgumentException(source + " gives " + maker.display(made));
        }
        List<byte[]> seeds = new ArrayList<>();
        for (Value seed : made.value().listItems()) {
            seeds.add(((BinaryValue) seed).octetsFromHere());
        }
        return seeds;
    }

    private static List<byte[]> readSeeds(String names, Path repository) throws IOException {
        List<byte[]> seeds = new ArrayList<>();
        for (String name : names.split(" ")) {
            byte[] whole = Files.readAllBytes(repository.resolve(SEED_FILES).resolve(name));
            if (whole.length > LARGEST_SEED) {
                throw new IllegalArgumentException(name + " is too large to start from");
            }
            seeds.add(whole);
        }
        return seeds;
    }

    private static Interpreter makeInterpreter() {
        Bounds bounds = Bounds.standard().withTimeLimit(Duration.ofSeconds(5));
        for (WebExtensionProvider provider : ServiceLoader.load(WebExtensionProvider.class)) {
            bounds = bounds.add(provider.provide());
        }
        return SuiteHost.anInterpreterFor(bounds);
    }

    private void run(long from, long cases) throws IOException {
        requireSoundSeeds();
        for (long number = from; number < from + cases; number++) {
            Random draw = new Random(number * SPREADS_CASE_NUMBERS);
            byte[] seed = target.seeds().get((int) Math.floorMod(number, (long) target.seeds().size()));
            System.out.println("case\t" + number);
            judge(number, change(seed, draw));
        }
        System.out.println("done\t" + cases + "\t" + outOfMemory);
    }

    private void requireSoundSeeds() {
        for (byte[] seed : target.seeds()) {
            ScriptOutcome outcome = evaluate(seed);
            if (!outcome.succeeded() || outcome.value() instanceof ErrorValue) {
                throw new IllegalArgumentException("a seed of " + target.name() + " is not read: "
                        + interpreter.display(outcome));
            }
        }
    }

    private void judge(long number, byte[] input) throws IOException {
        long started = System.nanoTime();
        String fault = findFaultReading(input);
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        if (fault.isEmpty() && took > SLOW_MILLISECONDS) {
            fault = "took " + took + " ms";
        }
        if (!fault.isEmpty()) {
            Files.write(found.resolve(target.name() + "-" + number + ".bin"), input);
            System.out.println("fault\t" + number + "\t" + fault);
        }
    }

    private String findFaultReading(byte[] input) {
        try {
            ScriptOutcome outcome = evaluate(input);
            if (!outcome.succeeded()) {
                return outcome.conclusion() + " " + outcome.display();
            }
            if (outcome.value() instanceof ErrorValue error && isOutOfMemory(error)) {
                outOfMemory++;
            }
            return "";
        } catch (Throwable escaped) {
            interpreter = null;
            return describe(escaped);
        }
    }

    private static boolean isOutOfMemory(ErrorValue error) {
        return error.readField("id").map(Molder::form).orElse("").equals("no-memory");
    }

    private static String describe(Throwable escaped) {
        StringBuilder where = new StringBuilder(escaped.toString());
        Arrays.stream(escaped.getStackTrace())
                .filter(frame -> frame.getClassName().startsWith("dev.jebol"))
                .limit(3)
                .forEach(frame -> where.append(" < ").append(frame.getFileName()).append(':').append(frame.getLineNumber()));
        return where.toString();
    }

    private ScriptOutcome evaluate(byte[] input) {
        if (interpreter == null || casesSinceMade >= CASES_FOR_ONE_INTERPRETER) {
            interpreter = makeInterpreter();
            interpreter.defineNewWordsIn(target.expression());
            casesSinceMade = 0;
        }
        casesSinceMade++;
        interpreter.define("data", BinaryValue.ofBytes(input));
        return interpreter.run("try [" + target.expression() + "\n]");
    }

    private static byte[] change(byte[] seed, Random draw) {
        byte[] changed = seed;
        int changes = 1 + draw.nextInt(MOST_CHANGES);
        for (int at = 0; at < changes && changed.length > 0; at++) {
            changed = changeOnce(changed, draw);
        }
        return changed;
    }

    private static byte[] changeOnce(byte[] before, Random draw) {
        int place = choosePlace(before.length, draw);
        return switch (draw.nextInt(8)) {
            case 0 -> replaceByte(before, place, before[place] ^ 1 << draw.nextInt(8));
            case 1 -> replaceByte(before, place, draw.nextInt(256));
            case 2, 3 -> replaceNumber(before, place, 1 << draw.nextInt(4),
                    BOUNDARIES[draw.nextInt(BOUNDARIES.length)], draw.nextBoolean());
            case 4 -> Arrays.copyOf(before, place);
            case 5 -> splice(before, place, new byte[0], Math.min(before.length - place, 1 + draw.nextInt(16)));
            case 6 -> {
                int span = Math.min(before.length - place, 1 + draw.nextInt(64));
                byte[] copied = Arrays.copyOfRange(before, place, place + span);
                yield splice(before, choosePlace(before.length, draw), copied, 0);
            }
            default -> {
                byte[] noise = new byte[1 + draw.nextInt(8)];
                draw.nextBytes(noise);
                yield splice(before, place, noise, 0);
            }
        };
    }

    private static int choosePlace(int length, Random draw) {
        return draw.nextInt(3) == 0 ? draw.nextInt(length) : draw.nextInt(Math.min(length, 256));
    }

    private static byte[] replaceByte(byte[] before, int place, int octet) {
        byte[] after = before.clone();
        after[place] = (byte) octet;
        return after;
    }

    private static byte[] replaceNumber(byte[] before, int place, int wide, long number, boolean littleEnd) {
        byte[] after = before.clone();
        for (int at = 0; at < wide && place + at < after.length; at++) {
            after[place + at] = (byte) (number >> 8 * (littleEnd ? at : wide - 1 - at));
        }
        return after;
    }

    private static byte[] splice(byte[] before, int place, byte[] added, int removed) {
        byte[] after = new byte[before.length + added.length - removed];
        System.arraycopy(before, 0, after, 0, place);
        System.arraycopy(added, 0, after, place, added.length);
        System.arraycopy(before, place + removed, after, place + added.length, before.length - place - removed);
        return after;
    }
}
