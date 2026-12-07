package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@SuppressWarnings("restricted")
final class WinRt {

    static final int OK = 0;
    static final int NO_INTERFACE = 0x80004002;
    static final int FAILED = 0x80004005;
    static final UUID UNKNOWN = UUID.fromString("00000000-0000-0000-C000-000000000046");
    static final UUID AGILE = UUID.fromString("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90");
    static final FunctionDescriptor QUERY_INTERFACE = FunctionDescriptor.of(ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    static final FunctionDescriptor COUNT = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS);

    private static final UUID PARAMETERIZED_NAMESPACE = UUID.fromString("11f47ad5-7b73-42c0-abae-878b1e16adee");
    private static final int MULTITHREADED = 1;
    private static final int LOCAL_SERVER = 4;
    private static final int MULTIPLE_USE = 1;
    private static final int RELEASE = 2;
    private static final int QUERY = 0;
    private static final long GUID_BYTES = 16;
    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena FOREVER = Arena.global();

    private final SymbolLookup combase = SymbolLookup.libraryLookup("combase", FOREVER);
    private final SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32", FOREVER);

    static final class Failure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final int result;

        Failure(String what, int result) {
            super(what + " failed with 0x" + Integer.toHexString(result));
            this.result = result;
        }

        int result() {
            return result;
        }
    }

    void enterApartment() {
        int ignoredAlreadyEntered = (int) call(function(combase, "RoInitialize",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)), MULTITHREADED);
    }

    MemorySegment factory(String className, UUID wanted) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment name = string(className);
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            int result = (int) call(function(combase, "RoGetActivationFactory", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                    name, guid(arena, wanted), answer);
            deleteString(name);
            check(result, "the factory of " + className);
            return answer.get(ValueLayout.ADDRESS, 0);
        }
    }

    MemorySegment activate(String className) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment name = string(className);
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            int result = (int) call(function(combase, "RoActivateInstance", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)), name, answer);
            deleteString(name);
            check(result, "making a " + className);
            return answer.get(ValueLayout.ADDRESS, 0);
        }
    }

    MemorySegment query(MemorySegment object, UUID wanted) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            check((int) method(object, QUERY, QUERY_INTERFACE).invokeWithArguments(object, guid(arena, wanted), answer),
                    "asking for " + wanted);
            return answer.get(ValueLayout.ADDRESS, 0);
        } catch (Failure failed) {
            throw failed;
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    void release(MemorySegment object) {
        if (!object.equals(MemorySegment.NULL)) {
            call(method(object, RELEASE, COUNT), object);
        }
    }

    int invoke(MemorySegment object, int slot, List<MemoryLayout> shape, Object... arguments) {
        List<MemoryLayout> withThis = new ArrayList<>();
        withThis.add(ValueLayout.ADDRESS);
        withThis.addAll(shape);
        List<Object> given = new ArrayList<>();
        given.add(object);
        given.addAll(List.of(arguments));
        MethodHandle handle = method(object, slot,
                FunctionDescriptor.of(ValueLayout.JAVA_INT, withThis.toArray(MemoryLayout[]::new)));
        try {
            return (int) handle.invokeWithArguments(given);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    MemorySegment string(String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            check((int) call(function(combase, "WindowsCreateString", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS)),
                    arena.allocateFrom(text, StandardCharsets.UTF_16LE), text.length(), answer), "making a string");
            return answer.get(ValueLayout.ADDRESS, 0);
        }
    }

    String read(MemorySegment string) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment length = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment characters = (MemorySegment) call(function(combase, "WindowsGetStringRawBuffer",
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)), string, length);
            int count = length.get(ValueLayout.JAVA_INT, 0);
            return new String(characters.reinterpret(2L * count).toArray(ValueLayout.JAVA_CHAR));
        }
    }

    void deleteString(MemorySegment string) {
        call(function(combase, "WindowsDeleteString", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)),
                string);
    }

    int registerClassObject(UUID classId, MemorySegment factory, MemorySegment cookie) {
        try (Arena arena = Arena.ofConfined()) {
            return (int) call(function(ole32, "CoRegisterClassObject", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS)), guid(arena, classId), factory, LOCAL_SERVER, MULTIPLE_USE, cookie);
        }
    }

    static MemorySegment object(List<MemorySegment> methods) {
        MemorySegment vtable = FOREVER.allocate(ValueLayout.ADDRESS, methods.size());
        for (int slot = 0; slot < methods.size(); slot++) {
            vtable.setAtIndex(ValueLayout.ADDRESS, slot, methods.get(slot));
        }
        MemorySegment object = FOREVER.allocate(ValueLayout.ADDRESS);
        object.set(ValueLayout.ADDRESS, 0, vtable);
        return object;
    }

    static MemorySegment upcall(MethodHandle target, FunctionDescriptor shape) {
        return LINKER.upcallStub(target, shape, FOREVER);
    }

    static List<MemorySegment> unknownMethods(Set<UUID> interfaces) {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodHandle query = MethodHandles.insertArguments(lookup.findStatic(WinRt.class, "answerQuery",
                    MethodType.methodType(int.class, Set.class, MemorySegment.class, MemorySegment.class,
                            MemorySegment.class)), 0, interfaces);
            MethodHandle count = lookup.findStatic(WinRt.class, "countOne",
                    MethodType.methodType(int.class, MemorySegment.class));
            return List.of(upcall(query, QUERY_INTERFACE), upcall(count, COUNT), upcall(count, COUNT));
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static int answerQuery(Set<UUID> interfaces, MemorySegment self, MemorySegment wanted, MemorySegment answer) {
        MemorySegment out = answer.reinterpret(ValueLayout.ADDRESS.byteSize());
        UUID asked = readGuid(wanted);
        if (asked.equals(UNKNOWN) || asked.equals(AGILE) || interfaces.contains(asked)) {
            out.set(ValueLayout.ADDRESS, 0, self);
            return OK;
        }
        out.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
        return NO_INTERFACE;
    }

    private static int countOne(MemorySegment self) {
        return 1;
    }

    static UUID readGuid(MemorySegment pointer) {
        ByteBuffer bytes = pointer.reinterpret(GUID_BYTES).asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
        long high = (Integer.toUnsignedLong(bytes.getInt()) << 32) | ((bytes.getShort() & 0xFFFFL) << 16)
                | (bytes.getShort() & 0xFFFFL);
        return new UUID(high, bytes.order(ByteOrder.BIG_ENDIAN).getLong());
    }

    static UUID parameterizedIid(String signature) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(ByteBuffer.allocate((int) GUID_BYTES)
                    .putLong(PARAMETERIZED_NAMESPACE.getMostSignificantBits())
                    .putLong(PARAMETERIZED_NAMESPACE.getLeastSignificantBits()).array());
            byte[] hash = sha1.digest(signature.getBytes(StandardCharsets.UTF_8));
            hash[6] = (byte) ((hash[6] & 0x0F) | 0x50);
            hash[8] = (byte) ((hash[8] & 0x3F) | 0x80);
            ByteBuffer bytes = ByteBuffer.wrap(hash, 0, (int) GUID_BYTES);
            return new UUID(bytes.getLong(), bytes.getLong());
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    static String classSignature(String className, UUID defaultInterface) {
        return "rc(" + className + ";{" + defaultInterface + "})";
    }

    static String interfaceSignature(UUID generic, String... arguments) {
        return "pinterface({" + generic + "};" + String.join(";", arguments) + ")";
    }

    static MemorySegment guid(Arena arena, UUID uuid) {
        ByteBuffer bytes = ByteBuffer.allocate((int) GUID_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        long high = uuid.getMostSignificantBits();
        bytes.putInt((int) (high >>> 32));
        bytes.putShort((short) (high >>> 16));
        bytes.putShort((short) high);
        bytes.order(ByteOrder.BIG_ENDIAN).putLong(uuid.getLeastSignificantBits());
        MemorySegment guid = arena.allocate(GUID_BYTES, Integer.BYTES);
        guid.copyFrom(MemorySegment.ofArray(bytes.array()));
        return guid;
    }

    static void check(int result, String what) {
        if (result < 0) {
            throw new Failure(what, result);
        }
    }

    private static MethodHandle function(SymbolLookup library, String name, FunctionDescriptor shape) {
        return LINKER.downcallHandle(library.find(name).orElseThrow(), shape);
    }

    private static MethodHandle method(MemorySegment object, int slot, FunctionDescriptor shape) {
        MemorySegment vtable = object.reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0)
                .reinterpret(ValueLayout.ADDRESS.byteSize() * (slot + 1));
        return LINKER.downcallHandle(vtable.getAtIndex(ValueLayout.ADDRESS, slot), shape);
    }

    private static Object call(MethodHandle handle, Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }
}
