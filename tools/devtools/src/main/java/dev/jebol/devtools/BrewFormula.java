package dev.jebol.devtools;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

record BrewFormula(AppDeclaration declaration, String command, String address, String checksum) {

    String write() {
        return """
                class %s < Formula
                  desc %s
                  homepage %s
                  url %s
                  sha256 %s
                %s
                  depends_on "openjdk@%d"

                  def install
                    libexec.install Dir["*"]
                    (bin/%s).write_env_script libexec/%s, Language::Java.java_home_env("%d")
                  end

                  test do
                    assert_path_exists libexec/%s
                    assert_predicate bin/%s, :executable?
                  end
                end
                """.formatted(className(), quote(declaration.summary()), quote(declaration.website().orElseThrow()),
                quote(address), quote(checksum),
                declaration.licence().map(licence -> "  license " + quote(licence) + "\n").orElse(""),
                JavaRequired.VERSION, quote(command), quote(command), JavaRequired.VERSION,
                quote(DesktopPackage.MAIN_JAR), quote(command));
    }

    private String className() {
        return Arrays.stream(command.split("-"))
                .map(part -> part.substring(0, 1).toUpperCase(Locale.ROOT) + part.substring(1))
                .collect(Collectors.joining());
    }

    private static String quote(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("#", "\\#").replace('\n', ' ') + '"';
    }
}
