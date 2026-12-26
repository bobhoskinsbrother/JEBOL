package dev.jebol.domain.eval;

import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BootDeclarationsTest {

    private final BootDeclarations declarations = new BootDeclarations();

    @Test
    @DisplayName("names sort into the order the source declares them in, and one it never declares goes last")
    void ordersNamesAsDeclared() {
        declarations.useFunctionDeclarations("""
                tint: native [{Mixes} a [tuple!]]
                blur: native [{Blurs} b [image!]]
                filter: native [{Filters} c [binary!]]
                form-oid: native [{Forms} d [binary!]]
                """);

        assertThat(List.of("nowhere", "form-oid", "filter", "tint", "blur").stream()
                .sorted(Comparator.comparingInt(declarations::declaredPosition)).collect(Lists.snapshot()))
                .containsExactly("tint", "blur", "filter", "form-oid", "nowhere");
    }
}
