package dev.jebol.optional.imagenatives;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PercentValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.WordValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class WhatEachImageNativeDeclaresTest {

    private static final Set<String> NOTHING = Set.of();

    private static final Set<Datatype> AN_IMAGE = Set.of(ImageValue.TYPE);

    private static final Set<Datatype> A_PAIR = Set.of(PairValue.TYPE);

    static Stream<Arguments> eachNameAndItsRefinements() {
        return Stream.of(
                Arguments.of(new GrayscaleNative(), "grayscale", NOTHING),
                Arguments.of(new LuminosityNative(), "luminosity", Set.of("luma")),
                Arguments.of(new HsvToRgbNative(), "hsv-to-rgb", NOTHING),
                Arguments.of(new RgbToHsvNative(), "rgb-to-hsv", NOTHING),
                Arguments.of(new ColorDistanceNative(), "color-distance", NOTHING),
                Arguments.of(new TintNative(), "tint", NOTHING),
                Arguments.of(new PremultiplyNative(), "premultiply", NOTHING),
                Arguments.of(new BlurNative(), "blur", NOTHING),
                Arguments.of(new ResizeNative(), "resize", Set.of("filter", "blur")),
                Arguments.of(new ImageDiffNative(), "image-diff", Set.of("part")));
    }

    static Stream<Arguments> eachPictureNativeAndItsParameters() {
        return Stream.of(
                Arguments.of(new PremultiplyNative(), List.of(Parameter.of("image", AN_IMAGE))),
                Arguments.of(new BlurNative(),
                        List.of(Parameter.of("image", AN_IMAGE),
                                Parameter.of("radius", TypesetValue.NUMBER.members()))),
                Arguments.of(new ResizeNative(),
                        List.of(Parameter.of("image", AN_IMAGE),
                                Parameter.of("size", Set.of(PairValue.TYPE,
                                        PercentValue.TYPE, IntegerValue.TYPE)),
                                Parameter.belongTo("filter", "name",
                                        Set.of(WordValue.TYPE, IntegerValue.TYPE)),
                                Parameter.belongTo("blur", "factor",
                                        TypesetValue.NUMBER.members()))),
                Arguments.of(new ImageDiffNative(),
                        List.of(Parameter.of("a", AN_IMAGE),
                                Parameter.of("b", AN_IMAGE),
                                Parameter.belongTo("part", "offset", A_PAIR),
                                Parameter.belongTo("part", "size", A_PAIR))));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("eachNameAndItsRefinements")
    @DisplayName("each answers to its Rebol name with the refinements Rebol declares")
    void declaresItsNameAndRefinements(DefaultNative definition, String name, Set<String> refinements) {
        assertThat(definition.nativeName()).isEqualTo(name);
        assertThat(definition.refinementsDeclaredApart()).isEqualTo(refinements);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("eachPictureNativeAndItsParameters")
    @DisplayName("and takes the arguments Rebol declares")
    void takesItsParameters(DefaultNative definition, List<Parameter> parameters) {
        assertThat(definition.parametersAsWritten()).isEqualTo(parameters);
    }

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            grayscale 10.20.30                                      | 20
            grayscale 10.20.30.40                                   | 20
            grayscale 255.255.254                                   | 254
            i: make image! [1x1 10.20.30] grayscale i i/1           | 20.20.20.255
            luminosity 10.20.30                                     | 18
            luminosity/luma 10.20.30                                | 18
            luminosity 255.255.255                                  | 254
            i: make image! [1x1 10.20.30] luminosity i i/1          | 18.18.18.255
            hsv-to-rgb 0.255.255                                    | 255.0.0
            hsv-to-rgb 100.200.150                                  | 32.150.73
            hsv-to-rgb 0.0.77                                       | 77.77.77
            hsv-to-rgb 255.255.255                                  | 255.0.255
            hsv-to-rgb 1.2.3.4                                      | 3.2.2.4
            rgb-to-hsv 255.0.0                                      | 0.255.255
            rgb-to-hsv 10.200.30                                    | 89.242.200
            rgb-to-hsv 0.0.0                                        | 0.0.0
            rgb-to-hsv 200.10.100                                   | 236.242.200
            rgb-to-hsv 1.2.3.4                                      | 148.170.3.4
            color-distance 0.0.0 255.255.255                        | 764.833315173967
            color-distance 10.20.30 10.20.30                        | 0.0
            color-distance 255.0.0 0.0.255                          | 569.973683603024
            tint 100.100.100 200.0.0 0.5                            | 150.50.50
            tint 100.100.100 200.0.0 0                              | 100.100.100
            tint 100.100.100 200.0.0 1                              | 200.0.0
            tint 100.100.100 200.0.0 2                              | 200.0.0
            tint 100.100.100 200.0.0 50%                            | 150.50.50
            tint 100.100.100.7 200.0.0 0.25                         | 125.75.75.7
            i: make image! [1x1 100.100.100] tint i 200.0.0 0.5 i/1 | 150.50.50.255
            """)
    @DisplayName("each colour native answers what Rebol answers")
    void answersWhatRebolAnswers(String source, String wanted) {
        assertThat(answerTo(source)).isEqualTo(wanted);
    }

    @Test
    @DisplayName("COLOR-DISTANCE refuses anything but a tuple, naming the argument")
    void colorDistanceRefusesADecimal() {
        assertThat(answerTo("e: try [color-distance 1.2 3.4.5] reduce [e/id e/arg1 e/arg2]"))
                .isEqualTo("[expect-arg color-distance a]");
    }

    @Test
    @DisplayName("the catalogue of filters names the fifteen RESIZE takes, in Rebol's order")
    void catalogueNamesEveryFilter() {
        assertThat(answerTo("system/catalog/filters")).isEqualTo(
                "[Point Box Triangle Hermite Hanning Hamming Blackman Gaussian Quadratic Cubic Catrom "
                        + "Mitchell Lanczos Bessel Sinc]");
    }
}
