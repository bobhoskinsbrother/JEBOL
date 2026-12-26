plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "vault"
    version = "1.0.0"
    jvmProvider = "dev.jebol.extension.vault.VaultOnTheJvm"
}

dependencies {
    "functionalTestImplementation"(testFixtures(project(":extensions:postgres")))
    "functionalTestRuntimeOnly"(project(":extensions:postgres"))
}
