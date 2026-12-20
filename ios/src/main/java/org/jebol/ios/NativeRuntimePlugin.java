package org.jebol.ios;

import org.jebol.adapter.web.Utf8EncoderKeepsSurrogatePairsWhole;
import org.teavm.interop.Address;
import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassHolderTransformerContext;
import org.teavm.model.AccessLevel;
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
import java.util.Map;
import java.util.Optional;

public class NativeRuntimePlugin implements TeaVMPlugin {

    @Override
    public void install(TeaVMHost host) {
        host.add(new SecureRandomFromEntropy());
        host.add(new CloneArraysByItemSize());
        host.add(new BlockingCallsOnOneThread());
        host.add(new RandomAccessFileClosesItsFile());
        host.add(new FileAttributesFromStat());
        host.add(new FileTimeKeepsItsInstant());
        host.add(new CollectionKeepsNextObjectIntact());
        host.add(new Utf8EncoderKeepsSurrogatePairsWhole());
        host.add(new NativeInterruptionChecks());
        host.add(new FolderTreeFromTheRoot());
    }

    private static final class FolderTreeFromTheRoot implements ClassHolderTransformer {

        private static final ValueType PATH = ValueType.object("java.nio.file.Path");
        private static final ValueType ATTRIBUTES = ValueType.arrayOf(
                ValueType.object("java.nio.file.attribute.FileAttribute"));

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.nio.file.Files")) {
                return;
            }
            MethodHolder create = holder.getMethod(new MethodDescriptor("createDirectories", PATH, ATTRIBUTES, PATH));
            ProgramEmitter emitter = ProgramEmitter.create(create, context.getHierarchy());
            emitter.invoke(FolderTree.class.getName(), "createWithParents", PATH, emitter.var(1, PATH)).returnValue();
        }
    }

    private static final class NativeInterruptionChecks implements ClassHolderTransformer {

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("org.jebol.application.Interpreter")) {
                return;
            }
            MethodHolder reason = holder.getMethod(new MethodDescriptor("reasonToStop", Optional.class));
            MethodHolder original = new MethodHolder(new MethodDescriptor("boundedReasonToStop", Optional.class));
            original.setLevel(AccessLevel.PRIVATE);
            original.setProgram(reason.getProgram());
            holder.addMethod(original);
            ProgramEmitter emitter = ProgramEmitter.create(reason, context.getHierarchy());
            ValueEmitter self = emitter.var(0, ValueType.object(holder.getName()));
            emitter.invoke(NativeInterruptions.class, "reasonToStop", Optional.class,
                    self.invokeSpecial("boundedReasonToStop", Optional.class)).returnValue();
        }
    }

    private static final class CollectionKeepsNextObjectIntact implements ClassHolderTransformer {

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("org.teavm.runtime.GC")) {
                return;
            }
            MethodHolder gaps = holder.getMethod(new MethodDescriptor("storeGapsInCardTable", void.class));
            ProgramEmitter marking = ProgramEmitter.create(gaps, context.getHierarchy());
            marking.invoke(NativeHeap.class, "markGaps", void.class,
                    marking.getField(holder.getName(), "totalChunks", ValueType.INTEGER));
            marking.exit();

            MethodHolder fixHeap = holder.getMethod(new MethodDescriptor("fixHeap", void.class));
            ProgramEmitter emitter = ProgramEmitter.create(fixHeap, context.getHierarchy());
            ValueEmitter freeChunks = emitter.getField(holder.getName(), "freeChunks", ValueType.INTEGER);
            emitter.when(freeChunks.isGreaterThan(emitter.constant(0))).thenDo(() -> {
                ValueEmitter chunk = emitter.getField(holder.getName(), "currentChunk",
                        ValueType.object("org.teavm.runtime.FreeChunk"));
                ValueEmitter start = chunk.invokeVirtual("toAddress", Address.class);
                ValueEmitter limit = emitter.getField(holder.getName(), "currentChunkLimit", ValueType.parse(Address.class));
                emitter.when(start.invokeVirtual("isLessThan", boolean.class, limit).isTrue()).thenDo(() -> {
                    chunk.setField("classReference", emitter.constant(0));
                    chunk.setField("size", limit.invokeVirtual("toLong", long.class)
                            .sub(start.invokeVirtual("toLong", long.class)).cast(int.class));
                });
            });
            emitter.exit();
        }
    }

    private static final class FileAttributesFromStat implements ClassHolderTransformer {

        private static final ValueType VIRTUAL_FILE = ValueType.object("org.teavm.runtime.fs.VirtualFile");
        private static final ValueType C_VIRTUAL_FILE = ValueType.object("org.teavm.backend.c.runtime.fs.CVirtualFile");
        private static final ValueType FILE_TIME = ValueType.object("java.nio.file.attribute.FileTime");
        private static final Map<String, String> READERS = Map.of(
                "lastModifiedTime", "modified",
                "lastAccessTime", "accessed",
                "creationTime", "created",
                "size", "size");

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.nio.file.impl.DefaultFileSystemProvider$2")) {
                return;
            }
            READERS.forEach((method, reader) -> {
                ValueType answer = method.equals("size") ? ValueType.LONG : FILE_TIME;
                MethodHolder attribute = holder.getMethod(new MethodDescriptor(method, answer));
                ProgramEmitter emitter = ProgramEmitter.create(attribute, context.getHierarchy());
                ValueEmitter self = emitter.var(0, ValueType.object(holder.getName()));
                ValueEmitter path = self.getField("val$vfile", VIRTUAL_FILE)
                        .cast(C_VIRTUAL_FILE)
                        .getField("path", ValueType.object("java.lang.String"));
                emitter.invoke(FileStat.class.getName(), reader, answer, path).returnValue();
            });
        }
    }

    private static final class FileTimeKeepsItsInstant implements ClassHolderTransformer {

        private static final int PARAMETERS_OF_VALUE_UNIT_AND_INSTANT = 3;

        @Override
        public void transformClass(ClassHolder holder, ClassHolderTransformerContext context) {
            if (!holder.getName().equals("java.nio.file.attribute.FileTime")) {
                return;
            }
            MethodHolder constructor = holder.getMethods().stream()
                    .filter(method -> method.getName().equals("<init>")
                            && method.parameterCount() == PARAMETERS_OF_VALUE_UNIT_AND_INSTANT)
                    .findFirst()
                    .orElseThrow();
            ProgramEmitter emitter = ProgramEmitter.create(constructor, context.getHierarchy());
            ValueEmitter self = emitter.var(0, ValueType.object(holder.getName()));
            self.invokeSpecial("java.lang.Object", "<init>");
            self.setField("value", emitter.var(1, holder.getField("value").getType()));
            self.setField("unit", emitter.var(2, holder.getField("unit").getType()));
            self.setField("instant", emitter.var(3, holder.getField("instant").getType()));
            emitter.exit();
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
            emitter.invoke(CloneWithItemSize.class, "cloneObject", Object.class,
                    emitter.var(1, Object.class)).returnValue();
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
