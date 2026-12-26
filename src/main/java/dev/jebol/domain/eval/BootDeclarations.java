package dev.jebol.domain.eval;

import dev.jebol.domain.read.TranscodeResult;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NativeValue;
import dev.jebol.domain.value.OperatorValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.ParameterKind;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.LitWordValue;
import dev.jebol.domain.value.RefinementValue;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.WordValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class BootDeclarations {

    private static final int HEADER_IS_WORD_REBOL_AND_ITS_BLOCK = 2;

    private static final AnyBlockValue SPEC_EVERY_DATATYPE_TEST_HAS =
            BlockValue.of(List.of(
                    StringValue.of("Returns TRUE if it is this type."),
                    WordValue.of("value"),
                    BlockValue.of(List.of(WordValue.of("any-type!")))));

    private String datatypeSpecSource = "";

    private Map<String, DatatypeSpec> datatypeSpecs;

    private String functionDeclarationSource = "";

    private Map<String, AnyBlockValue> declaredSpecs;

    private Map<String, Integer> declaredPositions;

    private String operatorTableSource = "";

    private String errorCatalogueSource = "";

    public List<Value> rowsBelowHeader(String source) {
        try {
            List<Value> values =
                    Transcoder.transcode(source).values().orElseThrow().remaining();
            return values.subList(
                    Math.min(HEADER_IS_WORD_REBOL_AND_ITS_BLOCK, values.size()),
                    values.size());
        } catch (RuntimeException unreadable) {
            return List.of();
        }
    }

    public void useDatatypeSpecs(String source) {
        this.datatypeSpecSource = source;
        this.datatypeSpecs = null;
    }

    public void useFunctionDeclarations(String source) {
        this.functionDeclarationSource = source;
        this.declaredSpecs = null;
    }

    public void useOperatorTable(String source) {
        this.operatorTableSource = source;
    }

    public void useErrorCatalogue(String source) {
        this.errorCatalogueSource = source;
    }

    public List<Value> operatorRows() {
        return rowsBelowHeader(operatorTableSource);
    }

    public List<Value> errorCatalogueRows() {
        return rowsBelowHeader(errorCatalogueSource);
    }

    public Optional<DatatypeSpec> findDatatypeSpec(Datatype datatype) {
        return Optional.ofNullable(readDatatypeSpecs().get(datatype.spelling()));
    }

    public AnyBlockValue specFor(NativeValue built) {
        if (built.ownSpec().isPresent()) {
            return built.ownSpec().orElseThrow();
        }
        AnyBlockValue declared = readDeclaredSpecs().get(built.nativeName());
        if (declared != null) {
            return declared;
        }
        return specBlockFor(built.parameters());
    }

    public AnyBlockValue listFunctionWords(Value function) {
        return switch (function) {
            case OperatorValue operator -> listFunctionWords(operator.underlying());
            case NativeValue built -> specFor(built).declaredParameters();
            default -> (AnyBlockValue) function.reflect(WordValue.of("words"));
        };
    }

    public int declaredPosition(String nativeName) {
        readDeclaredSpecs();
        return declaredPositions.getOrDefault(nativeName, Integer.MAX_VALUE);
    }

    public AnyBlockValue makeSpecEveryDatatypeTestHas() {
        return SPEC_EVERY_DATATYPE_TEST_HAS;
    }

    private Map<String, DatatypeSpec> readDatatypeSpecs() {
        if (datatypeSpecs == null) {
            datatypeSpecs = Collections.unmodifiableMap(readSpecsFrom(datatypeSpecSource));
        }
        return datatypeSpecs;
    }

    private Map<String, DatatypeSpec> readSpecsFrom(String source) {
        Map<String, DatatypeSpec> read = new LinkedHashMap<>();
        List<Value> values = rowsBelowHeader(source);
        for (int at = 0; at + 1 < values.size(); at++) {
            if (!(values.get(at) instanceof AnyWordValue declaring)
                    || !(values.get(at + 1) instanceof AnyBlockValue row)) {
                continue;
            }
            List<Value> said = row.remaining();
            if (said.size() >= 2
                    && said.get(0) instanceof AnyStringValue title
                    && said.get(1) instanceof AnyWordValue category) {
                read.put(declaring.canonical(),
                        new DatatypeSpec(title.text(), category.canonical()));
            }
        }
        return read;
    }

    private Map<String, AnyBlockValue> readDeclaredSpecs() {
        if (declaredSpecs != null) {
            return declaredSpecs;
        }
        Map<String, AnyBlockValue> found = new LinkedHashMap<>();
        try {
            TranscodeResult read = Transcoder.transcode(functionDeclarationSource);
            List<Value> values = read.values().map(AnyBlockValue::remaining).orElse(List.of());
            for (int at = 0; at + 2 < values.size(); at++) {
                if (values.get(at) instanceof SetWordValue declaring
                        && values.get(at + 1) instanceof AnyWordValue kind
                        && (kind.canonical().equals("native")
                                || kind.canonical().equals("action")
                                || kind.canonical().equals("command"))
                        && values.get(at + 2) instanceof BlockValue spec) {
                    found.putIfAbsent(declaring.canonical(), spec);
                }
            }
        } catch (RuntimeException unreadable) {
            found.clear();
        }
        Map<String, Integer> positions = new HashMap<>();
        found.keySet().forEach(name -> positions.put(name, positions.size()));
        declaredPositions = Collections.unmodifiableMap(positions);
        declaredSpecs = Collections.unmodifiableMap(found);
        return declaredSpecs;
    }

    private AnyBlockValue specBlockFor(List<Parameter> parameters) {
        List<Value> spec = new ArrayList<>();
        Set<String> refinementsWritten = new HashSet<>();
        for (Parameter parameter : parameters) {
            if (parameter.kind() == ParameterKind.REFINEMENT) {
                refinementsWritten.add(parameter.name());
            }
            parameter.owningRefinement().filter(refinementsWritten::add)
                    .ifPresent(owner -> spec.add(RefinementValue.of(owner)));
            switch (parameter.kind()) {
                case REFINEMENT -> spec.add(RefinementValue.of(parameter.name()));
                case HARD_QUOTED -> spec.add(GetWordValue.of(parameter.name()));
                case SOFT_QUOTED -> spec.add(LitWordValue.of(parameter.name()));
                case RETURN_TYPE -> spec.add(SetWordValue.of("return"));
                default -> spec.add(WordValue.of(parameter.name()));
            }
            if (!parameter.acceptedTypes().isEmpty()
                    && !parameter.acceptedTypes().equals(TypesetValue.ANY_TYPE.members())) {
                spec.add(BlockValue.of(parameter.acceptedTypes().stream()
                        .sorted(Comparator.comparing(Datatype::spelling))
                        .<Value>map(type -> WordValue.of(type.literalSpelling())).collect(Lists.snapshot())));
            }
        }
        return BlockValue.of(spec);
    }
}
