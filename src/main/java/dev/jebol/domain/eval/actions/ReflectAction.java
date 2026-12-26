package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.BootDeclarations;
import dev.jebol.domain.eval.DatatypeSpec;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.VectorQuery;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class ReflectAction extends DefaultNative implements ActionValue {

    private final BootDeclarations declarations;

    public ReflectAction(BootDeclarations declarations) {
        this.declarations = declarations;
    }

    @Override
    public String nativeName() {
        return "reflect";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value"),
                Parameter.of("field", Set.of(WordValue.TYPE)));
    }

    @Override
    public boolean reachesPortActor() {
        return false;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyWordValue field = (AnyWordValue) arguments.get(1);
            Value reflected = arguments.get(0) instanceof DateValue date
                    ? QueryAction.readDateField(date, field, evaluator)
                    : reflect(arguments.get(0), field);
            return field.canonical().equals("words") && reflected instanceof AnyBlockValue words
                    ? withFreshWords(words)
                    : reflected;
        };
    }

    private static Value withFreshWords(AnyBlockValue words) {
        return BlockValue.of(words.remaining().stream().map(LineMarks::unmarked).collect(Lists.snapshot()));
    }

    private Value reflect(Value subject, AnyWordValue field) {
        return switch (subject) {
            case UnsetValue nothing -> throw Raised.cannotUse(nothing, this);
            case VectorValue vector -> reflectFrom(vector, field);
            case Datatype represents -> declarations.findDatatypeSpec(represents)
                    .map(described -> reflectFrom(described, represents, field))
                    .orElseGet(NoneValue::none);
            case NativeValue built -> reflectFrom(built, built, field);
            case OperatorValue operator -> reflectFromBehind(operator, field);
            case Value anythingElse -> anythingElse.reflect(field);
        };
    }

    private Value reflectFrom(VectorValue vector, AnyWordValue field) {
        return field.canonical().equals("spec")
                ? VectorQuery.vectorSpec(vector)
                : VectorQuery.readField(vector, field.canonical()).orElseThrow(
                        () -> Raised.cannotUse(vector, field.spelling()));
    }

    private Value reflectFrom(DatatypeSpec described, Datatype represents, AnyWordValue field) {
        return switch (field.canonical()) {
            case "title" -> StringValue.of(described.title());
            case "type" -> WordValue.of(described.category());
            case "spec" -> new ObjectValue(describeTitleAndType(described));
            default -> throw Raised.cannotUse(represents, field.spelling());
        };
    }

    private Context describeTitleAndType(DatatypeSpec described) {
        Context fields = Context.root();
        fields.register("title", StringValue.of(described.title()));
        fields.register("type", WordValue.of(described.category()));
        return fields;
    }

    private Value reflectFrom(NativeValue built, Value asked, AnyWordValue field) {
        return switch (field.canonical()) {
            case "spec" -> declarations.specFor(built).copyAsCode().unbindInPlace(true);
            case "words" -> declarations.specFor(built).declaredParameters();
            case "types" -> built.listTypesets();
            case "title" -> declarations.specFor(built).findTitle();
            case "body" -> NoneValue.none();
            default -> throw Raised.cannotUse(asked, field.spelling());
        };
    }

    private Value reflectFromBehind(OperatorValue operator, AnyWordValue field) {
        return switch (operator.underlying()) {
            case NativeValue behind -> reflectFrom(behind, operator, field);
            case Value behind -> behind.reflect(field);
        };
    }
}
