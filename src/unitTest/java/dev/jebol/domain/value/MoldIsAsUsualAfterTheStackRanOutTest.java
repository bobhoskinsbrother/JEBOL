package dev.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class MoldIsAsUsualAfterTheStackRanOutTest {

    private static final int TIMES_LOADED_AFRESH = 24;
    private static final int SMALL_STACK = 1 << 18;

    private static final String AS_USUAL = """
            [
                #{01}
            ]""";

    public static final class RunsOutOfStack implements IntFunction<List<String>> {

        private static final int MOLDS_THAT_WARM_UP = 30_000;
        private static final int OVERFLOWS = 60;
        private static final int COARSE_STEP = 60;

        private final BlockValue lined = blockOnItsOwnLine(BinaryValue.of(1));

        private static BlockValue blockOnItsOwnLine(Value item) {
            BlockValue block = BlockValue.of(item);
            block.storage().setLineBreakAt(1, true);
            return block;
        }

        private static BlockValue nestDeeperThanTheStackHolds() {
            BlockValue deep = blockOnItsOwnLine(BinaryValue.of(1));
            for (int level = 0; level < 6_000; level++) {
                deep = blockOnItsOwnLine(deep);
            }
            return deep;
        }

        private Supplier<String> chooseMold(int chosen) {
            return switch (chosen % 4) {
                case 0 -> () -> Molder.mold(lined);
                case 1 -> () -> Molder.moldFlat(lined);
                case 2 -> () -> Molder.moldWithin(lined, 0, Molder::mold);
                default -> () -> Molder.writeBinariesInBase(2, () -> Molder.mold(lined));
            };
        }

        private static int moldAtDepth(int depth, Supplier<String> mold) {
            return depth == 0 ? mold.get().length() : 1 + moldAtDepth(depth - 1, mold);
        }

        private static boolean overflowsAtDepth(int depth, Supplier<String> mold) {
            try {
                moldAtDepth(depth, mold);
                return false;
            } catch (StackOverflowError expected) {
                return true;
            }
        }

        private static int findLastDepthThatFits(Supplier<String> mold) {
            int depth = COARSE_STEP;
            while (!overflowsAtDepth(depth, mold)) {
                depth += COARSE_STEP;
            }
            return depth - COARSE_STEP;
        }

        @Override
        public List<String> apply(int chosen) {
            Supplier<String> mold = chooseMold(chosen);
            for (int warmed = 0; warmed < MOLDS_THAT_WARM_UP; warmed++) {
                moldAtDepth(3, mold);
            }
            List<String> moldedAfterwards = new ArrayList<>();
            int depth = findLastDepthThatFits(mold);
            while (moldedAfterwards.size() < OVERFLOWS) {
                if (overflowsAtDepth(depth, mold)) {
                    moldedAfterwards.add(Molder.mold(lined));
                }
                depth += 1 + chosen % 3;
            }
            overflowsAtDepth(0, () -> Molder.mold(nestDeeperThanTheStackHolds()));
            moldedAfterwards.add(Molder.mold(lined));
            return moldedAfterwards;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> moldAfterRunningOutOfStack(int chosen) throws Exception {
        URL[] core = {
                Molder.class.getProtectionDomain().getCodeSource().getLocation(),
                RunsOutOfStack.class.getProtectionDomain().getCodeSource().getLocation()};
        List<String> molded = new ArrayList<>();
        try (URLClassLoader afresh = new URLClassLoader(core, ClassLoader.getPlatformClassLoader())) {
            IntFunction<List<String>> runsOut = (IntFunction<List<String>>) afresh
                    .loadClass(RunsOutOfStack.class.getName()).getConstructor().newInstance();
            Thread small = new Thread(null, () -> molded.addAll(runsOut.apply(chosen)), "small stack", SMALL_STACK);
            small.start();
            small.join();
        }
        return molded;
    }

    @Test
    @DisplayName("a value molds as usual after the stack ran out while another was being molded")
    void moldsAsUsualAfterwards() throws Exception {
        for (int time = 0; time < TIMES_LOADED_AFRESH; time++) {
            assertThat(moldAfterRunningOutOfStack(time)).as("round %s", time)
                    .hasSizeGreaterThan(RunsOutOfStack.OVERFLOWS).containsOnly(AS_USUAL);
        }
    }
}
