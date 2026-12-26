plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(CORE_JAVA)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(CORE_JAVA)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror", "-proc:none"))
}

group = "dev.jebol"
version = JEBOL_VERSION
