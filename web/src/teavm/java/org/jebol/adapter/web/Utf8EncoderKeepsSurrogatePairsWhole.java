package org.jebol.adapter.web;

import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassHolderTransformerContext;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.ValueType;
import org.teavm.model.emit.ProgramEmitter;

public final class Utf8EncoderKeepsSurrogatePairsWhole implements ClassHolderTransformer {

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
