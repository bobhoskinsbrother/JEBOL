package org.jebol.application;

import org.jebol.domain.eval.CompressionMethod;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.host.ImagePort;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

public interface Command {

    List<Value> arguments();

    Set<String> refinements();

    Value evaluate(AnyBlockValue block);

    HandleValue makeHandle(String type, Object held);

    <T> T unwrap(Value handle, Class<T> type);

    Optional<String> handleKind(Value value);

    CommandFiles files();

    /**
     * The host's network, once the script has been granted it and SECURE's net policy allows this
     * address. Raises the refusal otherwise.
     */
    CommandNetwork network(Value address);

    /**
     * Waits on the script's thread for work on another thread, and ends early, by throwing, when
     * the script is stopped. That thread calls {@link #wake()} when the answer may have changed.
     */
    void waitUntil(BooleanSupplier finished);

    /** Ends the pause between two looks in {@link #waitUntil}. Any thread may call it. */
    void wake();

    Raised failure(ErrorCategory category, String id, Value... arguments);

    /**
     * Makes COMPRESS and DECOMPRESS use this method under this name in this interpreter, as
     * {@code RL_REGISTER_COMPRESS_METHOD} does, and adds a name not seen before to
     * {@code system/catalog/compressions}.
     */
    void registerCompression(String name, CompressionMethod method);

    /** Makes COMPRESS and DECOMPRESS use the built-in method of this name again, undoing any registration. */
    void restoreBuiltInCompression(String name);

    /** What {@code system/<field>/...} holds in this interpreter, or none. */
    Value readSystemField(String field, String... deeper);

    Postbox postbox();

    String canonicalSpellingFor(AnyWordValue word);

    void writeLine(String text);

    Optional<byte[]> readFile(String path);

    ImagePort imageCodec();
}
