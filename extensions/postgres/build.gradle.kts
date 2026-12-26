plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "postgres"
    version = "1.0.0"
    jvmProvider = "dev.jebol.extension.postgres.PostgresOnTheJvm"
}

dependencies {
    jvmLibraries("org.postgresql:postgresql:42.7.15") {
        isTransitive = false
    }
}
