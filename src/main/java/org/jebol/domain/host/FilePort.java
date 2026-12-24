package org.jebol.domain.host;

import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.Value;

import java.util.Optional;
import java.util.function.Function;

/**
 * Where a script's reading and writing goes.
 *
 * <p>A port the domain owns and an adapter implements, so the evaluator never
 * touches a filesystem. There is no default implementation on purpose: a
 * script with no port reaches nothing, because a host that has not thought
 * about what a script may read has not decided that it may read everything.
 *
 * <p>Every method may throw {@link Denied}, which the boundary turns into an
 * ordinary {@code error!} a script could catch.
 */
public interface FilePort {

    /** The contents of a file, exactly as stored. */
    byte[] readBytes(String path);

    /** Replaces a file's contents, making the file when it is not there. */
    void write(String path, byte[] contents);

    /**
     * Overwrites from a position never past the file's size, leaving the
     * rest of the file as it was, and making the file when it is not there.
     */
    void writeAt(String path, long position, byte[] contents);

    /** Adds to the end of a file, making it when it is not there. */
    void appendTo(String path, byte[] contents);

    default void finishWriting(String path) {
    }

    interface Held extends AutoCloseable {

        Held NOTHING = () -> {
        };

        @Override
        void close();
    }

    default Held holdOpen(String path) {
        return Held.NOTHING;
    }

    /** Whether there is anything at that path. */
    boolean exists(String path);

    /**
     * The directory a relative path counts from, with a slash at its end.
     *
     * <p>Spoken in the port's own terms rather than the machine's: it begins
     * at the root the port was given, so a script granted a filesystem rooted
     * at one directory never learns where that directory sits.
     */
    String workingDirectory();

    /**
     * The same path written the way the machine outside would understand it.
     *
     * <p>For the one case where a path leaves the interpreter altogether: a
     * redirect handed to a program CALL is about to run. The program is not
     * inside the sandbox and cannot be told a path that only means something
     * in here. Every other reader wants {@link #workingDirectory} instead.
     */
    String hostPath(String path);

    /**
     * The path a script names a place on the machine by, or empty when this
     * port reaches nothing there.
     *
     * <p>The inverse of {@link #hostPath}. A port that confines a script to a
     * root answers the path beneath the root, after following every link, and
     * empty for anywhere outside it, so the machine's own path is never told;
     * a port rooted at the machine's own root confines nothing and answers the
     * path as given. Specified in {@code spec/embed.allium} as
     * AConfinedScriptsHomeIsInsideItsRoot.
     */
    Optional<String> findScriptPath(String hostPath);

    default void acceptFileFromOutsideRoot(String hostFile) {
    }

    default void fetchThrough(Function<String, Optional<byte[]>> fetch) {
    }

    default boolean comesFromUrl(String path) {
        return false;
    }

    /**
     * Moves to another directory.
     *
     * <p>The directory belongs to the port and not to the Java process. A
     * host runs many interpreters at once and each must be able to sit in
     * a different directory, thus this must not move any other.
     */
    void changeDirectory(String path);

    /** Makes a directory, and says nothing if there is one there already. */
    void makeDirectory(String path, boolean andItsParents);

    /**
     * Removes a file or an empty directory, and says whether there was one.
     *
     * <p>Three outcomes and not two, because the C's DELETE arm has three:
     * {@code if (result >= 0) return R_ARG2; if (result == -2) return R_FALSE;
     * Trap1(RE_NO_DELETE, path);}. The {@code -2} is {@code -ENOENT}, so
     * nothing to delete is false rather than a failure, and every other reason
     * it could not be done is a failure rather than false.
     *
     * <p>Which is why asking first would be the wrong shape. A caller that
     * checks whether something is there and then deletes it has two answers
     * where the filesystem gave one, and they can disagree between the two
     * calls.
     */
    boolean delete(String path);

    /** Gives a file another name. */
    void rename(String from, String to);

    /** The names in a directory, each on its own. */
    java.util.List<String> listFileNames(String path);

    /**
     * Whether a wildcard matches these names without regard to case, as
     * Windows matches them for R3's READ of a pattern. False unless the port
     * says otherwise.
     */
    default boolean ignoresCaseInNames() {
        return false;
    }

    /** Whether the path names a directory rather than a file. */
    boolean isDirectory(String path);

    /**
     * What TO-REAL-FILE answers: the canonical absolute path of something that
     * is there as a {@code file!}, or none.
     *
     * <p>Canonical means symbolic links resolved and every {@code .} and
     * {@code ..} removed, which is why it can only be answered for a path that
     * exists: there is nothing to resolve otherwise. None rather than a thrown
     * failure, because "not there" is a true answer to the question.
     */
    Value resolvedFile(String path);

    String locationFor(String path);

    default String sourceAddressFor(String path) {
        return locationFor(path);
    }

    /**
     * What the host knows about one thing on its filesystem, or empty when
     * there is nothing there.
     *
     * <p>Empty rather than a refusal, because "there is nothing there" is an
     * answer a script has to be able to act on: Rebol's own DELETE-DIR leans
     * on it. The refusal is for the service, and it happens before this is
     * reached.
     *
     * <p>What QUERY answers, and the only thing that answers it. SIZE? and
     * MODIFIED? are one line each over QUERY rather than separate crossings
     * of the boundary, so there is one place for the host to be asked and one
     * place for it to be wrong.
     */
    Optional<FileInformation> describe(String path);

    /** Why a port refused. Carries an error id the boundary reports. */
    final class Denied extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private static final int OPEN_FAILED = 3;

        public static final String SECURITY = "security";

        public static final String READ_ONLY = "read-only";

        public static final String NAME_NO_FILE_CAN_HAVE = "outside-root";

        private final transient String errorId;
        private final transient String subject;
        private final transient Optional<Integer> code;

        public Denied(String errorId, String because) {
            this(errorId, because, "");
        }

        /** The same, naming the path the refusal is about. */
        public Denied(String errorId, String because, String subject) {
            this(errorId, because, subject, Optional.of(OPEN_FAILED));
        }

        /** The same, with the number the C reports beside the path, or none where it reports none. */
        public Denied(String errorId, String because, String subject, Optional<Integer> code) {
            super(because, null, false, false);
            this.errorId = errorId;
            this.subject = subject;
            this.code = code;
        }

        public String errorId() {
            return errorId;
        }

        public String subject() {
            return subject;
        }

        public Denied naming(String written) {
            return new Denied(errorId, getMessage(), written, code);
        }

        public boolean isSecurityRefusal() {
            return errorId.equals(SECURITY);
        }

        public boolean isNameNoFileCanHave() {
            return errorId.equals(NAME_NO_FILE_CAN_HAVE);
        }

        /** Whether the host refused the script rather than the file, so the refusal reaches the script as it is. */
        public boolean isRefusedByHost() {
            return isSecurityRefusal() || errorId.equals(READ_ONLY);
        }

        public Raised raise() {
            if (subject.isEmpty()) {
                return new Raised(ErrorValue.of(ErrorCategory.ACCESS, errorId, getMessage()));
            }
            return raiseNaming(FileValue.of(subject));
        }

        public Raised raiseNaming(Value file) {
            return new Raised(code
                    .map(number -> ErrorValue.of(ErrorCategory.ACCESS, errorId, getMessage(),
                            file, IntegerValue.of(number)))
                    .orElseGet(() -> ErrorValue.of(ErrorCategory.ACCESS, errorId, getMessage(), file)));
        }
    }

    /** A port that refuses everything, which is what a script gets by default. */
    static FilePort none() {
        return new FilePort() {
            @Override
            public byte[] readBytes(String path) {
                throw refuse();
            }

            @Override
            public String workingDirectory() {
                throw refuse();
            }

            @Override
            public String hostPath(String path) {
                throw refuse();
            }

            @Override
            public Optional<String> findScriptPath(String hostPath) {
                throw refuse();
            }

            @Override
            public void changeDirectory(String path) {
                throw refuse();
            }

            @Override
            public void makeDirectory(String path, boolean andItsParents) {
                throw refuse();
            }

            @Override
            public boolean delete(String path) {
                throw refuse();
            }

            @Override
            public void rename(String from, String to) {
                throw refuse();
            }

            @Override
            public java.util.List<String> listFileNames(String path) {
                throw refuse();
            }

            @Override
            public boolean isDirectory(String path) {
                throw refuse();
            }

            @Override
            public Value resolvedFile(String path) {
                throw refuse();
            }

            @Override
            public String locationFor(String path) {
                throw refuse();
            }

            @Override
            public java.util.Optional<FileInformation> describe(String path) {
                throw refuse();
            }

            @Override
            public void write(String path, byte[] contents) {
                throw refuse();
            }

            @Override
            public void writeAt(String path, long position, byte[] contents) {
                throw refuse();
            }

            @Override
            public void appendTo(String path, byte[] contents) {
                throw refuse();
            }

            @Override
            public boolean exists(String path) {
                throw refuse();
            }

            private Denied refuse() {
                return new Denied("no-port",
                        "this interpreter was given no filesystem to reach");
            }
        };
    }
}
