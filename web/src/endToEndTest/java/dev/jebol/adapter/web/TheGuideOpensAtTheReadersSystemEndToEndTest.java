package dev.jebol.adapter.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static dev.jebol.testing.OnEachTarget.elsewhere;
import static dev.jebol.testing.OnEachTarget.expected;
import static dev.jebol.testing.OnEachTarget.on;
import static dev.jebol.testing.TestTarget.WEB_MAC;
import static dev.jebol.testing.TestTarget.WEB_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class TheGuideOpensAtTheReadersSystemEndToEndTest {

    private static final Path GUIDE = Path.of("docs");
    private static final String FROM_ANOTHER_SITE = "<script src=.https://.*</script>";
    private static final String HIGHLIGHTS_CODE = """
            <script>const hljs = { registerLanguage() {}, highlightElement() {} };</script>""";

    private final PageBrowsers browsers;
    private HttpServer site;
    private String otherSites = "";

    TheGuideOpensAtTheReadersSystemEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void serveTheGuide() throws IOException {
        site = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        site.createContext("/", this::answer);
        site.start();
    }

    @AfterEach
    void stopServing() {
        site.stop(0);
    }

    private void answer(HttpExchange asked) throws IOException {
        try (asked) {
            Path file = GUIDE.resolve(asked.getRequestURI().getPath().substring(1));
            if (!Files.isRegularFile(file)) {
                asked.sendResponseHeaders(404, -1);
                return;
            }
            byte[] body = Files.readAllBytes(file);
            if (file.toString().endsWith(".html")) {
                body = new String(body, StandardCharsets.UTF_8).replaceAll(FROM_ANOTHER_SITE, "")
                        .replace("<main>", otherSites + "<main>").getBytes(StandardCharsets.UTF_8);
            }
            String type = Files.probeContentType(file);
            asked.getResponseHeaders().set("Content-Type", file.toString().endsWith(".js") ? "text/javascript" : type);
            asked.sendResponseHeaders(200, body.length);
            asked.getResponseBody().write(body);
        }
    }

    private WebDriver open(AnOperatorAtThePage operator, String page) {
        WebDriver browser = operator.browser();
        browser.get("http://127.0.0.1:" + site.getAddress().getPort() + "/" + page);
        return browser;
    }

    private AnOperatorAtThePage anOperator() {
        return new AnOperatorAtThePage(browsers, "chrome", "http://127.0.0.1:" + site.getAddress().getPort() + "/").opensThePage();
    }

    private static List<String> tabsShown(WebDriver browser) {
        return browser.findElements(By.cssSelector(".tab")).stream().filter(WebElement::isDisplayed)
                .map(pane -> pane.getDomAttribute("data-tab")).toList();
    }

    private static String thisSystem() {
        return expected(on(WEB_MAC, "Mac"), on(WEB_WINDOWS, "Windows"), elsewhere("Linux"));
    }

    @Test
    @DisplayName("the downloads are those of the reader's system, and another system's are a press away and remembered")
    void opensAtTheReadersSystem() {
        otherSites = HIGHLIGHTS_CODE;
        try (AnOperatorAtThePage operator = anOperator()) {
            WebDriver browser = open(operator, "start/download.html");
            assertThat(tabsShown(browser)).isNotEmpty().containsOnly(thisSystem());

            String another = expected(on(WEB_MAC, "Windows"), elsewhere("Mac"));
            browser.findElement(By.xpath("//div[@class='tabs']//button[.='%s']".formatted(another))).click();
            assertThat(tabsShown(browser)).isNotEmpty().containsOnly(another);
            browser.navigate().refresh();
            assertThat(tabsShown(browser)).isNotEmpty().containsOnly(another);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Android", "iOS", "Web"})
    @DisplayName("a reader whose system or last choice a page has nothing for is shown one it has, and no empty space")
    void showsSomethingToEveryReader(String chosen) {
        try (AnOperatorAtThePage operator = anOperator()) {
            WebDriver browser = open(operator, "start/download.html");
            ((JavascriptExecutor) browser).executeScript("localStorage.setItem('platform', arguments[0])", chosen);
            browser.navigate().refresh();

            assertThat(tabsShown(browser)).isNotEmpty().containsOnly(thisSystem());
            open(operator, "start/access.html");
            assertThat(tabsShown(browser)).isNotEmpty().containsOnly(chosen);
        }
    }

    @Test
    @DisplayName("the tabs work with no internet, as in the guide that JEBOL carries")
    void worksWithNoInternet() {
        try (AnOperatorAtThePage operator = anOperator()) {
            assertThat(tabsShown(open(operator, "start/download.html"))).isNotEmpty().containsOnly(thisSystem());
        }
    }
}
