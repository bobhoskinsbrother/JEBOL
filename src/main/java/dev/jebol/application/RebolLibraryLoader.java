package dev.jebol.application;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.Outcome;
import dev.jebol.domain.read.LibraryFile;
import dev.jebol.domain.read.LibraryFileHeader;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.ModuleValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

final class RebolLibraryLoader {

    private static final String DECLARATION = "the-declaration";
    private static final String BOOT_MEZZ = "boot-mezz";
    private static final String INTO_SYS = "-> sys";
    private static final String STORE_WAITING_MODULE = "sys/load-module/delay";
    private static final String WRITE_WAITING_MODULE = """
            do func [header code] [
                append mold/only compose/deep/only [
                    Rebol [
                        Version: (any [select header 'version 0.0.0])
                        Title:   (select header 'title)
                        Name:    (select header 'name)
                        Date:    (select header 'date)
                        Author:  (select header 'author)
                        Exports: (select header 'exports)
                        Needs:   (select header 'needs)
                    ]
                ] mold/only code
            ]
            """;

    private final RebolFiles rebolFiles;
    private final Context systemContext;
    private final Context systemInternals;
    private final SystemPaths systemPaths;
    private final Consumer<String> runStep;
    private final Map<String, String> borrowedLoadFailures = new LinkedHashMap<>();
    private final List<String> libraryOrder;
    private boolean schemesAreRegistered;

    RebolLibraryLoader(RebolFiles rebolFiles, Context systemContext,
                       Context systemInternals, Consumer<String> runStep) {
        this.rebolFiles = rebolFiles;
        this.libraryOrder = LibraryOrder.arrange(rebolFiles.orderTxt().textSource(), OptionalLibraryFiles.found());
        this.systemContext = systemContext;
        this.systemInternals = systemInternals;
        this.systemPaths = new SystemPaths(systemContext);
        this.runStep = runStep;
    }

    void supplySymbolsAndModules(Evaluator evaluator) {
        evaluator.symbols().useBootSymbols(rebolFiles.bootSymbolsTxt().textSource());
        evaluator.useBundledModules(this::readBundledModule);
    }

    void declareSystemObject(Evaluator evaluator) {
        AnyBlockValue sysobjs = rebolFiles.sysobj().readLibraryFile().body();
        Context sysobjsContext = Context.makeChildOf(systemContext);
        declareSetWordsOf(sysobjs, sysobjsContext, AssignmentMayLand.HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE);
        AnyBlockValue systemObjects = rebolFiles.systemObject().readLibraryFile().body();
        Context systemObjectsContext = Context.makeChildOf(systemContext);
        systemObjectsContext.register(DECLARATION, Binder.bind(sysobjs, sysobjsContext));
        declareSetWordsOf(systemObjects, systemObjectsContext, AssignmentMayLand.HERE_OR_IN_WHATEVER_IS_ABOVE);
        Outcome outcome = evaluator.evaluate(Binder.bind(systemObjects, systemObjectsContext), systemObjectsContext);
        if (outcome instanceof Outcome.Raised(ErrorValue failure)) {
            throw new IllegalStateException("the system object would not build from Rebol's declaration: " + failure);
        }
    }

    void load(Evaluator evaluator) {
        runBootStep(rebolFiles.modules());
        declareEverySystemWordBeforeBindingAny();
        declareEveryLibraryWordBeforeBindingAny();
        declareWordsPreludeSets();
        for (String entry : libraryOrder) {
            loadBorrowed(evaluator, entry);
        }
    }

    void registerSchemes() {
        if (schemesAreRegistered || !systemInternals.contains("make-scheme")) {
            return;
        }
        schemesAreRegistered = true;
        runBootStep(rebolFiles.schemes());
    }

    void registerWebSocketSchemes() {
        runStep.accept("""
                do func [/local name] [
                    foreach name [ws wss] [
                        sys/make-scheme compose [
                            name: (to lit-word! name)
                            title: "WebSocket"
                            spec: system/standard/port-spec-net
                            awake: func [event] [true]
                        ]
                    ]
                ]
                """);
    }

    void handOverToStart() {
        runBootStep(rebolFiles.handOverToStart());
        leaveBannerForStartToBuild();
    }

    void placeModulesDirectory() {
        runBootStep(rebolFiles.modulesDirectory());
    }

    Map<String, String> borrowedLoadFailures() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(borrowedLoadFailures));
    }

    private void loadBorrowed(Evaluator evaluator, String entry) {
        String name = LibraryOrder.fileNameIn(entry);
        RebolFile borrowed = rebolFiles.mezzDir(name);
        if (borrowed.equals(rebolFiles.mezzTail())) {
            registerSchemes();
        }
        if (!borrowed.isLibraryFile()) {
            borrowedLoadFailures.put(name, borrowed.readTranscoded().error().orElseThrow().toString());
            return;
        }
        LibraryFileHeader header = borrowed.outline().header();
        Outcome outcome = header.asksForDelay()
                ? storeWaitingModule(evaluator, borrowed)
                : header.declaresModule() || isProtocolAndSoModuleWhateverItsHeaderSays(name)
                ? loadAsModule(evaluator, borrowed.readLibraryFile().body(), header)
                : entry.endsWith(INTO_SYS)
                        ? loadAsSystemFile(evaluator, borrowed.readLibraryFile().body())
                        : loadInto(evaluator, borrowed.readLibraryFile().body(), systemContext);
        if (outcome instanceof Outcome.Raised(ErrorValue failure)) {
            borrowedLoadFailures.put(name, failure.toString());
        }
        if (borrowed.equals(rebolFiles.baseFuncs())) {
            loadPrelude(evaluator);
        }
    }

    private void runBootStep(RebolFile step) {
        runStep.accept(step.textSource());
    }


    private AnyBlockValue readPrelude() {
        return rebolFiles.prelude().readLibraryFile().body();
    }

    private void declareWordsPreludeSets() {
        declareWords(rebolFiles.prelude().outline().wordsSet(), systemContext,
                AssignmentMayLand.HERE_OR_IN_WHATEVER_IS_ABOVE);
    }

    private void loadPrelude(Evaluator evaluator) {
        AnyBlockValue body = readPrelude();
        Outcome outcome = evaluator.evaluate(Binder.bind(body, systemContext), systemContext);
        if (outcome instanceof Outcome.Raised(ErrorValue failure)) {
            throw new IllegalStateException("the prelude failed to load: " + failure);
        }
    }

    private Outcome loadAsSystemFile(Evaluator evaluator, AnyBlockValue body) {
        declareSetWordsOf(body, systemInternals, AssignmentMayLand.HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE);
        return evaluator.evaluate(Binder.bind(body, systemInternals), systemInternals);
    }

    private void declareEveryLibraryWordBeforeBindingAny() {
        for (String entry : libraryOrder) {
            String name = LibraryOrder.fileNameIn(entry);
            if (entry.endsWith(INTO_SYS) || isProtocolAndSoModuleWhateverItsHeaderSays(name)) {
                continue;
            }
            RebolFile borrowed = rebolFiles.mezzDir(name);
            if (borrowed.isLibraryFile() && !borrowed.outline().header().declaresModule()) {
                declareWords(borrowed.outline().wordsSet(), systemContext,
                        AssignmentMayLand.HERE_OR_IN_WHATEVER_IS_ABOVE);
            }
        }
    }

    private void declareEverySystemWordBeforeBindingAny() {
        for (String entry : libraryOrder) {
            if (!entry.endsWith(INTO_SYS)) {
                continue;
            }
            RebolFile borrowed = rebolFiles.mezzDir(LibraryOrder.fileNameIn(entry));
            if (borrowed.isLibraryFile()) {
                declareWords(borrowed.outline().wordsSet(), systemInternals,
                        AssignmentMayLand.HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE);
            }
        }
    }

    private enum AssignmentMayLand {
        HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE,
        HERE_OR_IN_WHATEVER_IS_ABOVE
    }

    private void declareSetWordsOf(AnyBlockValue body, Context into, AssignmentMayLand canLand) {
        declareWords(body.setWordsFromHere(), into, canLand);
    }

    private void declareWords(List<AnyWordValue> words, Context into, AssignmentMayLand canLand) {
        for (AnyWordValue word : words) {
            if (!isAlreadyAnswered(into, word.canonical(), canLand)) {
                into.register(word.spelling());
            }
        }
    }

    private boolean isAlreadyAnswered(Context into, String canonical, AssignmentMayLand canLand) {
        return canLand == AssignmentMayLand.HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE
                ? into.holds(canonical)
                : into.contains(canonical);
    }

    private Outcome loadInto(Evaluator evaluator, AnyBlockValue body, Context target) {
        declareSetWordsOf(body, target, AssignmentMayLand.HERE_OR_IN_WHATEVER_IS_ABOVE);
        return evaluator.evaluate(Binder.bind(body, target), target);
    }

    private Outcome storeWaitingModule(Evaluator evaluator, RebolFile file) {
        if (file.waitingText().isEmpty()) {
            Outcome written = writeWaitingModule(evaluator, file);
            if (!(written instanceof Outcome.Completed(StringValue text))) {
                return written;
            }
            file.keepWaitingText(text.text());
        }
        return callWith(evaluator, STORE_WAITING_MODULE, StringValue.of(file.waitingText().orElseThrow()));
    }

    private Outcome writeWaitingModule(Evaluator evaluator, RebolFile file) {
        AnyBlockValue transcoded = file.readTranscoded().values().orElseThrow();
        return callWith(evaluator, WRITE_WAITING_MODULE,
                transcoded.remaining().get(1), LibraryFile.readFrom(transcoded).body());
    }

    private Outcome callWith(Evaluator evaluator, String source, Value... arguments) {
        List<Value> call = new ArrayList<>(Transcoder.transcode(source).values().orElseThrow().remaining());
        call.addAll(List.of(arguments));
        return evaluator.evaluate(Binder.bind(BlockValue.of(call), systemContext), systemContext);
    }

    private Outcome loadAsModule(Evaluator evaluator, AnyBlockValue body, LibraryFileHeader header) {
        Context own = Context.makeChildOf(systemContext);
        own.register("lib-local", new ObjectValue(Context.root()));
        for (String exported : header.exportedNames()) {
            if (!own.holds(exported)) {
                own.register(exported);
            }
        }
        declareSetWordsOf(body, own, AssignmentMayLand.HERE_ONLY_SHADOWING_WHATEVER_IS_ABOVE);
        Outcome outcome = evaluator.evaluate(Binder.bind(body, own), own);
        if (outcome instanceof Outcome.Raised) {
            return outcome;
        }
        for (String exported : header.exportedNames()) {
            if (own.holds(exported)) {
                systemContext.register(exported, own.ownSlotFor(exported).value());
            }
        }
        registerModule(header, own);
        return outcome;
    }

    private void registerModule(LibraryFileHeader header, Context own) {
        String name = header.moduleName();
        if (name.isEmpty() || !(systemPaths.follow("system", "modules") instanceof ObjectValue(Context context))) {
            return;
        }
        Context spec = Context.root();
        spec.register("name", WordValue.of(name));
        spec.register("type", WordValue.of("module"));
        spec.register("exports", BlockValue.of(header.exportedNames().stream().<Value>map(WordValue::of).collect(Lists.snapshot())));
        context.register(name, new ModuleValue(own, new ObjectValue(spec)));
    }

    private boolean isProtocolAndSoModuleWhateverItsHeaderSays(String fileName) {
        return fileName.startsWith("prot-");
    }

    private Optional<byte[]> readBundledModule(String name) {
        RebolFile module = rebolFiles.modulesDir(name);
        return module.exists() ? Optional.of(module.readBytes()) : Optional.empty();
    }

    private void leaveBannerForStartToBuild() {
        if (!(systemInternals.readValueAt(BOOT_MEZZ) instanceof AnyBlockValue protecting)) {
            return;
        }
        RebolFile banner = rebolFiles.mezzBanner();
        if (!banner.isLibraryFile()) {
            return;
        }
        List<Value> runFirst = new ArrayList<>(banner.readLibraryFile().body().remaining());
        runFirst.addAll(protecting.remaining());
        systemInternals.register(BOOT_MEZZ, BlockValue.of(runFirst));
    }
}
