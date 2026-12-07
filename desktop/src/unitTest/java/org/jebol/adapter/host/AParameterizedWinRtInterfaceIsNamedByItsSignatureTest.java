package org.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AParameterizedWinRtInterfaceIsNamedByItsSignatureTest {

    private static final UUID ITERABLE = UUID.fromString("faa585ea-6214-4217-afda-7f46de5869b3");

    @Test
    @DisplayName("IIterable of strings is the IID the Windows SDK's headers give it")
    void iterableOfStrings() {
        assertThat(WinRt.parameterizedIid(WinRt.interfaceSignature(ITERABLE, "string")))
                .isEqualTo(UUID.fromString("e2fcc7c1-3bfc-5a0b-b2b0-72e769d1cb7e"));
    }

    @Test
    @DisplayName("a runtime class is signed by its name and its default interface, and arguments join with semicolons")
    void signatures() {
        UUID handler = UUID.fromString("9de1c534-6ae1-11e0-84e1-18a905bcc53f");

        assertThat(WinRt.interfaceSignature(handler,
                WinRt.classSignature("A.B", UUID.fromString("a9c3bf62-4524-4989-8aa9-de019d2e551f")), "string"))
                .isEqualTo("pinterface({9de1c534-6ae1-11e0-84e1-18a905bcc53f};"
                        + "rc(A.B;{a9c3bf62-4524-4989-8aa9-de019d2e551f});string)");
    }
}
