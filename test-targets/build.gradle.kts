plugins {
    id("jebol-java")
    `java-library`
}

dependencies {
    compileOnly(platform("org.junit:junit-bom:5.11.4"))
    compileOnly("org.junit.platform:junit-platform-launcher")
}
