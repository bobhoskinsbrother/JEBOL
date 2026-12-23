plugins {
    id("jebol-optional")
}

tasks.named<Test>("endToEndTests") {
    val databaseServerRunsHere = System.getProperty("os.name") == "Linux"
    failOnNoDiscoveredTests = databaseServerRunsHere
}
