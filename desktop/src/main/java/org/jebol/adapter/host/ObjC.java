package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("restricted")
final class ObjC {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena FOREVER = Arena.global();
    private static final int BLOCK_IS_GLOBAL = 1 << 28;
    private static final long BLOCK_BYTES = 32;
    private static final long BLOCK_INVOKE_OFFSET = 16;

    private final SymbolLookup runtime = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", FOREVER);
    private final SymbolLookup blocks = SymbolLookup.libraryLookup("/usr/lib/system/libsystem_blocks.dylib", FOREVER);
    private final MemorySegment messageSend = runtime.find("objc_msgSend").orElseThrow();

    ObjC(List<String> frameworks) {
        frameworks.forEach(framework -> SymbolLookup.libraryLookup(
                "/System/Library/Frameworks/" + framework + ".framework/" + framework, FOREVER));
    }

    MemorySegment type(String name) {
        return (MemorySegment) call(function("objc_getClass", FunctionDescriptor.of(ValueLayout.ADDRESS,
                ValueLayout.ADDRESS)), FOREVER.allocateFrom(name));
    }

    MemorySegment selector(String name) {
        return (MemorySegment) call(function("sel_registerName", FunctionDescriptor.of(ValueLayout.ADDRESS,
                ValueLayout.ADDRESS)), FOREVER.allocateFrom(name));
    }

    MemorySegment send(MemorySegment receiver, String selector, Object... arguments) {
        List<MemoryLayout> shape = new ArrayList<>(List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        for (Object argument : arguments) {
            shape.add(layoutOf(argument));
        }
        return (MemorySegment) call(message(FunctionDescriptor.of(ValueLayout.ADDRESS,
                shape.toArray(MemoryLayout[]::new))), withReceiver(receiver, selector, arguments));
    }

    long sendForNumber(MemorySegment receiver, String selector, Object... arguments) {
        List<MemoryLayout> shape = new ArrayList<>(List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        for (Object argument : arguments) {
            shape.add(layoutOf(argument));
        }
        return (long) call(message(FunctionDescriptor.of(ValueLayout.JAVA_LONG, shape.toArray(MemoryLayout[]::new))),
                withReceiver(receiver, selector, arguments));
    }

    boolean sendForBoolean(MemorySegment receiver, String selector, Object... arguments) {
        List<MemoryLayout> shape = new ArrayList<>(List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        for (Object argument : arguments) {
            shape.add(layoutOf(argument));
        }
        return (boolean) call(message(FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN,
                shape.toArray(MemoryLayout[]::new))), withReceiver(receiver, selector, arguments));
    }

    double sendForDecimal(MemorySegment receiver, String selector) {
        return (double) call(message(FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, ValueLayout.ADDRESS,
                ValueLayout.ADDRESS)), receiver, selector(selector));
    }

    double[] sendForTwoDecimals(MemorySegment receiver, String selector) {
        StructLayout pair = MemoryLayout.structLayout(ValueLayout.JAVA_DOUBLE, ValueLayout.JAVA_DOUBLE);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = (MemorySegment) call(message(FunctionDescriptor.of(pair, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS)), arena, receiver, selector(selector));
            return new double[] {answer.get(ValueLayout.JAVA_DOUBLE, 0),
                    answer.get(ValueLayout.JAVA_DOUBLE, Double.BYTES)};
        }
    }

    MemorySegment string(String text) {
        return send(type("NSString"), "stringWithUTF8String:", FOREVER.allocateFrom(text));
    }

    String read(MemorySegment string) {
        if (string.equals(MemorySegment.NULL)) {
            return "";
        }
        return send(string, "UTF8String").reinterpret(Long.MAX_VALUE).getString(0);
    }

    String describe(MemorySegment error) {
        return read(send(error, "localizedDescription"));
    }

    MemorySegment block(MemorySegment invoke) {
        MemorySegment descriptor = FOREVER.allocate(2 * Long.BYTES, Long.BYTES);
        descriptor.set(ValueLayout.JAVA_LONG, Long.BYTES, BLOCK_BYTES);
        MemorySegment literal = FOREVER.allocate(BLOCK_BYTES, Long.BYTES);
        literal.set(ValueLayout.ADDRESS, 0, blocks.find("_NSConcreteGlobalBlock").orElseThrow());
        literal.set(ValueLayout.JAVA_INT, Long.BYTES, BLOCK_IS_GLOBAL);
        literal.set(ValueLayout.ADDRESS, BLOCK_INVOKE_OFFSET, invoke);
        literal.set(ValueLayout.ADDRESS, BLOCK_INVOKE_OFFSET + Long.BYTES, descriptor);
        return literal;
    }

    void callBlock(MemorySegment block, FunctionDescriptor shape, Object... arguments) {
        MemorySegment invoke = block.reinterpret(BLOCK_BYTES).get(ValueLayout.ADDRESS, BLOCK_INVOKE_OFFSET);
        List<Object> given = new ArrayList<>();
        given.add(block);
        given.addAll(List.of(arguments));
        call(LINKER.downcallHandle(invoke, shape), given.toArray());
    }

    MemorySegment makeClass(String name, String protocol, List<Method> methods) {
        MemorySegment made = (MemorySegment) call(function("objc_allocateClassPair", FunctionDescriptor.of(
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG)),
                type("NSObject"), FOREVER.allocateFrom(name), 0L);
        MethodHandle adding = function("class_addMethod", FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        for (Method method : methods) {
            call(adding, made, selector(method.selector()), method.implementation(), FOREVER.allocateFrom(method.types()));
        }
        MemorySegment followed = (MemorySegment) call(function("objc_getProtocol", FunctionDescriptor.of(
                ValueLayout.ADDRESS, ValueLayout.ADDRESS)), FOREVER.allocateFrom(protocol));
        if (!followed.equals(MemorySegment.NULL)) {
            call(function("class_addProtocol", FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS)), made, followed);
        }
        call(function("objc_registerClassPair", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)), made);
        return send(send(made, "alloc"), "init");
    }

    record Method(String selector, MemorySegment implementation, String types) {
    }

    static MemorySegment upcall(MethodHandle target, FunctionDescriptor shape) {
        return LINKER.upcallStub(target, shape, FOREVER);
    }

    private Object[] withReceiver(MemorySegment receiver, String selector, Object... arguments) {
        List<Object> given = new ArrayList<>(List.of(receiver, selector(selector)));
        given.addAll(List.of(arguments));
        return given.toArray();
    }

    private static MemoryLayout layoutOf(Object argument) {
        if (argument instanceof Long) {
            return ValueLayout.JAVA_LONG;
        }
        if (argument instanceof Boolean) {
            return ValueLayout.JAVA_BOOLEAN;
        }
        if (argument instanceof Double) {
            return ValueLayout.JAVA_DOUBLE;
        }
        return ValueLayout.ADDRESS;
    }

    private MethodHandle message(FunctionDescriptor shape) {
        return LINKER.downcallHandle(messageSend, shape);
    }

    private MethodHandle function(String name, FunctionDescriptor shape) {
        return LINKER.downcallHandle(runtime.find(name).orElseThrow(), shape);
    }

    private static Object call(MethodHandle handle, Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }
}
