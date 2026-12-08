import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

public class UpcallThreadExit {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
    private static final MethodHandle CREATE_THREAD = LINKER.downcallHandle(KERNEL32.findOrThrow("CreateThread"),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle WAIT = LINKER.downcallHandle(KERNEL32.findOrThrow("WaitForSingleObject"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle CLOSE = LINKER.downcallHandle(KERNEL32.findOrThrow("CloseHandle"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final int INFINITE = -1;

    private static final AtomicLong UPCALLS = new AtomicLong();
    private static final AtomicLong EXITED = new AtomicLong();
    private static final AtomicLong STARTED = new AtomicLong();
    private static final AtomicLong LOADED = new AtomicLong();
    private static volatile Object kept;

    static int run(MemorySegment argument) {
        UPCALLS.incrementAndGet();
        return 0;
    }

    public static void main(String[] arguments) throws Throwable {
        long seconds = Long.parseLong(arguments[0]);
        Set<String> beside = Arrays.stream(arguments).skip(1).collect(Collectors.toSet());
        System.out.println("pid " + ProcessHandle.current().pid() + " on " + Runtime.version() + " beside " + beside);
        MemorySegment start = LINKER.upcallStub(
                MethodHandles.lookup().findStatic(UpcallThreadExit.class, "run",
                        MethodType.methodType(int.class, MemorySegment.class)),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS), Arena.global());
        if (beside.contains("allocating")) {
            daemon("allocator", () -> {
                while (true) {
                    kept = new byte[256 * 1024];
                }
            });
        }
        if (beside.contains("starting")) {
            daemon("starter", () -> {
                while (true) {
                    Thread started = new Thread(STARTED::incrementAndGet);
                    started.start();
                    started.join();
                }
            });
        }
        if (beside.contains("loading")) {
            daemon("loader", () -> {
                while (true) {
                    try (Arena arena = Arena.ofConfined()) {
                        SymbolLookup.libraryLookup("winmm", arena).find("timeGetTime");
                    }
                    LOADED.incrementAndGet();
                }
            });
        }
        daemon("exiters", () -> {
            while (true) {
                MemorySegment[] handles = new MemorySegment[8];
                for (int each = 0; each < handles.length; each++) {
                    handles[each] = (MemorySegment) CREATE_THREAD.invokeExact(MemorySegment.NULL, 0L, start,
                            MemorySegment.NULL, 0, MemorySegment.NULL);
                }
                for (MemorySegment handle : handles) {
                    int waited = (int) WAIT.invokeExact(handle, INFINITE);
                    int closed = (int) CLOSE.invokeExact(handle);
                    EXITED.incrementAndGet();
                }
            }
        });
        for (long second = 1; second <= seconds; second++) {
            Thread.sleep(1000);
            System.out.println("second " + second + " upcalls " + UPCALLS.get() + " exited " + EXITED.get()
                    + " started " + STARTED.get() + " loaded " + LOADED.get());
        }
        System.out.println("no hang in " + seconds + " seconds");
        System.exit(0);
    }

    private interface Work {
        void run() throws Throwable;
    }

    private static void daemon(String name, Work work) {
        Thread thread = new Thread(() -> {
            try {
                work.run();
            } catch (Throwable failed) {
                failed.printStackTrace();
                System.exit(2);
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
    }
}
