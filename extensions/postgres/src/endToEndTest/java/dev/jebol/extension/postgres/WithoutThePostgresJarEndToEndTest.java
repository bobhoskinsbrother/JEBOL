package dev.jebol.extension.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WithoutThePostgresJarEndToEndTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("without the jar, import 'postgres fails as a module that cannot be found, and there is no scheme")
    void failsWithoutIt() throws Exception {
        ACommandLineRun ran = ACommandLineRun.in(directory).script("""
                Rebol []
                e: try [import 'postgres]
                print mold reduce [e/type e/id e/arg1 e/arg2 select system/schemes 'postgres]
                """);

        assertThat(ran.errors()).isEmpty();
        assertThat(ran.out()).containsExactly("""
                [access cannot-open postgres {module not found: it is an extension, in jebol-postgres.jar} _]""");
    }

    @Test
    @DisplayName("with it, the module is there, and a server that is not is an error")
    void importsWithIt() throws Exception {
        ACommandLineRun ran = ACommandLineRun.in(directory).withExtension().script("""
                Rebol []
                p: import 'postgres
                prin p/info
                e: try [p/open postgres://localhost:1]
                print copy/part e/arg1 16
                """);

        assertThat(ran.errors()).isEmpty();
        assertThat(ran.out()).containsExactly("driver: PostgreSQL JDBC Driver 42.7.15", "[POSTGRES] 08001");
    }
}
