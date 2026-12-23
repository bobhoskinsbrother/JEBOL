plugins {
    id("jebol-optional")
}

dependencies {
    listOf("unitTest", "functionalTest", "endToEndTest").forEach { suite ->
        add(sourceSets[suite].runtimeOnlyConfigurationName, project(":optional:delect"))
        add(sourceSets[suite].runtimeOnlyConfigurationName, project(":optional:image-codecs"))
    }
}
