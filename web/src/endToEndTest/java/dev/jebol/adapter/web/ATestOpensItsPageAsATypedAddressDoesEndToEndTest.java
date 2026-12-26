package dev.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class ATestOpensItsPageAsATypedAddressDoesEndToEndTest {

    private final PageBrowsers browsers;

    ATestOpensItsPageAsATypedAddressDoesEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"chrome", "firefox"})
    @DisplayName("the page is asked for as no other site's, and nothing is before it in the tab's history")
    void arrivesFromNowhere(String browserName) throws IOException {
        List<String> askers = new CopyOnWriteArrayList<>();
        try (ShippedRunner runner = new ShippedRunner()) {
            runner.serving("/", exchange -> {
                askers.add(exchange.getRequestHeaders().getFirst("Sec-Fetch-Site"));
                runner.respond(exchange, "<title>arrived</title>".getBytes(StandardCharsets.UTF_8), "text/html", 200);
            });
            try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, browserName, runner).opensThePage()) {
                operator.waitUntilTheTitleIs("arrived");

                assertThat(askers).containsExactly("none");
                assertThat(operator.runsInThePage("return history.length;")).isEqualTo(1L);
            }
        }
    }
}
