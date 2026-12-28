import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    id("org.springframework.boot") version "4.2.1"
    id("com.diffplug.spotless") version "8.12.0"
}

group = "com.allanshomelab"
// The release version. A watchman/vX.Y.Z tag must match it (docs/releasing.md).
version = "1.1.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    // Generates the OpenAPI contract (openapi.json) from the controllers. Not in Spring Boot's BOM.
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-api:3.3.1")

    testImplementation(platform(SpringBootPlugin.BOM_COORDINATES))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

springBoot {
    // Puts build.version etc. into /actuator/info.
    buildInfo()
}

spotless {
    java {
        googleJavaFormat("2.0.0")
    }
    kotlinGradle {
        ktlint()
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    // `./gradlew test -PupdateOpenapi` (or `just openapi`) rewrites openapi.json instead of
    // failing when it's stale.
    systemProperty("watchman.openapi.update", project.hasProperty("updateOpenapi"))
    systemProperty(
        "watchman.openapi.file",
        layout.projectDirectory
            .file("openapi.json")
            .asFile.path,
    )
    // A file collection, so a missing openapi.json (first run) is allowed.
    inputs.files(layout.projectDirectory.file("openapi.json")).withPropertyName("openapiJson")
}

// Only the executable jar is needed; skip the plain one.
tasks.jar {
    enabled = false
}
