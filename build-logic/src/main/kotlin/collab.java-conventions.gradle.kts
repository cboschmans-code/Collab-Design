import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    `java-library`
    id("com.diffplug.spotless")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun version(alias: String) = libs.findVersion(alias).get().requiredVersion

group = "com.schippernaasttilde.collab"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(version("java"))
    }
}

dependencies {
    listOf("spring-boot-bom", "spring-modulith-bom", "jmolecules-bom").forEach {
        val bom = platform(libs.findLibrary(it).get())
        implementation(bom)
        annotationProcessor(bom)
        testImplementation(bom)
    }
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial,-classfile"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // One JVM per test class at a time, on a quarter of the cores: some start containers.
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 4).coerceAtLeast(1)
    // With few cores, one JVM keeps the Spring contexts of all test classes.
    maxHeapSize = "1536m"
}

spotless {
    java {
        target("src/*/java/**/*.java")
        googleJavaFormat(version("google-java-format"))
        removeUnusedImports()
    }
}
