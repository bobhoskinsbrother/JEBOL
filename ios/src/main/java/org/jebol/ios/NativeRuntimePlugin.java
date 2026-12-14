package org.jebol.ios;

import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassHolderTransformerContext;
import org.teavm.model.Instruction;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.model.Variable;
import org.teavm.model.emit.ProgramEmitter;
import org.teavm.model.emit.ValueEmitter;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.runtime.RuntimeObject;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;

public class NativeRuntimePlugin implements TeaVMPlugin {

    @Override
    public void install(TeaVMHost host) {
        host.add(new SecureRandomFromEntropy());
        host.add(new CloneArraysByItemSize());
        host.add(new BlockingCallsOnOneThread());
        host.add(new RandomAccessFileClosesItsFile());
        host.add(new Utf8EncoderKeepsSurrogatePairsWhole());
    }

    private static final class Utf8EncoderKeepsSurrogatePairsWhole implements ClassHolderTransformer {

        private static final String CHARSET = "java.nio.charset.Charset";
        private static final String ENCODER = "java.nio.charset.CharsetEncoder";
        private static final String WHOLE_PAIRS_ENCODER = "java.nio.charset.impl.WholeSurrogatePairUTF8Encoder";

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.nio.charset.impl.UTF8Charset")) {
                return;
            }
            MethodHolder newEncoder = holder.getMethod(
                    new MethodDescriptor("newEncoder", ValueType.object(ENCODER)));
            ProgramEmitter emitter = ProgramEmitter.create(newEncoder, context.getHierarchy());
            emitter.construct(WHOLE_PAIRS_ENCODER, emitter.var(0, ValueType.object(CHARSET)))
                    .returnValue();
        }
    }

    private static final class RandomAccessFileClosesItsFile implements ClassHolderTransformer {

        private static final ValueType ACCESSOR = ValueType.object("org.teavm.runtime.fs.VirtualFileAccessor");

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.io.RandomAccessFile")) {
                return;
            }
            MethodHolder close = holder.getMethod(new MethodDescriptor("close", void.class));
            ProgramEmitter emitter = ProgramEmitter.create(close, context.getHierarchy());
            ValueEmitter self = emitter.var(0, ValueType.object(holder.getName()));
            ValueEmitter accessor = self.getField("accessor", ACCESSOR);
            emitter.when(accessor.isNotNull()).thenDo(() -> accessor.invokeVirtual("close"));
            self.setField("accessor", emitter.constantNull(ACCESSOR));
            emitter.exit();
        }
    }

    private static final class BlockingCallsOnOneThread implements ClassHolderTransformer {

        private static final MethodReference OBJECT_WAIT =
                new MethodReference(Object.class, "wait", long.class, void.class);
        private static final MethodReference QUEUE_REMOVE =
                new MethodReference(ReferenceQueue.class, "remove", long.class, Reference.class);
        private static final MethodReference WAIT_ON =
                new MethodReference(OneThread.class, "waitOn", Object.class, long.class, void.class);
        private static final MethodReference REMOVE_AFTER_COLLECTION = new MethodReference(
                OneThread.class, "removeAfterCollection", ReferenceQueue.class, long.class, Reference.class);

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().startsWith("org.jebol.")) {
                return;
            }
            for (MethodHolder method : holder.getMethods()) {
                Program program = method.getProgram();
                if (program == null) {
                    continue;
                }
                for (int index = 0; index < program.basicBlockCount(); index++) {
                    for (Instruction instruction : program.basicBlockAt(index)) {
                        if (instruction instanceof InvokeInstruction invoke) {
                            redirect(invoke);
                        }
                    }
                }
            }
        }

        private static void redirect(InvokeInstruction invoke) {
            MethodReference target = invoke.getMethod();
            MethodReference replacement;
            if (isCallTo(target, OBJECT_WAIT)) {
                replacement = WAIT_ON;
            } else if (isCallTo(target, QUEUE_REMOVE)) {
                replacement = REMOVE_AFTER_COLLECTION;
            } else {
                return;
            }
            Variable receiver = invoke.getInstance();
            Variable milliseconds = invoke.getArguments().get(0);
            invoke.setType(InvocationType.SPECIAL);
            invoke.setInstance(null);
            invoke.setMethod(replacement);
            invoke.setArguments(receiver, milliseconds);
        }

        private static boolean isCallTo(MethodReference target, MethodReference blocking) {
            return target.getDescriptor().equals(blocking.getDescriptor())
                    && (target.getClassName().equals(blocking.getClassName())
                    || blocking.getClassName().equals("java.lang.Object"));
        }
    }

    private static final class CloneArraysByItemSize implements ClassHolderTransformer {

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.lang.Object")) {
                return;
            }
            MethodHolder cloneLowLevel = holder.getMethod(
                    new MethodDescriptor("cloneLowLevel", RuntimeObject.class, RuntimeObject.class));
            ProgramEmitter emitter = ProgramEmitter.create(cloneLowLevel, context.getHierarchy());
            emitter.invoke(CloneWithItemSize.class, "cloneLowLevel", RuntimeObject.class,
                    emitter.var(1, RuntimeObject.class)).returnValue();
        }
    }

    private static final class SecureRandomFromEntropy implements ClassHolderTransformer {

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.security.SecureRandom")) {
                return;
            }
            MethodHolder nextBytes = holder.getMethod(new MethodDescriptor("nextBytes", byte[].class, void.class));
            ProgramEmitter emitter = ProgramEmitter.create(nextBytes, context.getHierarchy());
            emitter.invoke(Entropy.class, "fill", emitter.var(1, byte[].class));
            emitter.exit();
        }
    }
}
