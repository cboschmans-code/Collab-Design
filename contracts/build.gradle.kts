import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    id("collab.java-conventions")
    alias(libs.plugins.openapi.generator)
}

val avroTools = configurations.create("avroTools")

dependencies {
    avroTools(libs.avro.tools) { isTransitive = false }

    api(libs.avro)
    // What the generated OpenAPI interfaces and models compile against.
    api("org.springframework:spring-web")
    api("org.springframework:spring-context")
    api("jakarta.validation:jakarta.validation-api")
    api("jakarta.annotation:jakarta.annotation-api")
    api("tools.jackson.core:jackson-databind")
    compileOnly("jakarta.servlet:jakarta.servlet-api")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
}

val generateAvro = tasks.register<JavaExec>("generateAvro") {
    description = "Generates Java classes from the Avro schemas."
    val schemas = layout.projectDirectory.dir("avro")
    // First, because the other schemas refer to these by name.
    val common = listOf("EventHeader.avsc", "WorkspaceRole.avsc")
    val output = layout.buildDirectory.dir("generated/avro")
    inputs.dir(schemas)
    outputs.dir(output)
    classpath = avroTools
    mainClass = "org.apache.avro.tool.Main"
    args("compile", "-string", "schema")
    args(common.map { schemas.file(it).asFile.path })
    args(schemas.asFileTree.matching { exclude(common) }.files.map { it.path }.sorted())
    args(output.get().asFile.path)
}

// One spec per module, plus the internal API that canvas sync calls.
val specs = listOf("auth", "messaging", "canvas", "canvas-internal", "assets", "worker")

val openApiTasks = specs.map { spec ->
    val packageName = spec.replace("-", "")
    tasks.register<GenerateTask>("generateOpenApi${spec.split("-").joinToString("") { it.replaceFirstChar(Char::uppercase) }}") {
        description = "Generates server interfaces from $spec.yaml."
        generatorName = "spring"
        inputSpec = layout.projectDirectory.file("openapi/$spec.yaml")
        // The specs share common.yaml, which the plugin does not track by itself.
        inputs.file("openapi/common.yaml")
        outputDir = layout.buildDirectory.dir("generated/openapi/$spec")
        // Outside the app's root package, so Spring Modulith does not see it as a module.
        apiPackage = "com.schippernaasttilde.contracts.$packageName.api"
        modelPackage = "com.schippernaasttilde.contracts.$packageName.model"
        // Files that are no longer generated would otherwise stay and be compiled.
        cleanupOutput = true
        generateApiTests = false
        generateModelTests = false
        typeMappings = mapOf("OffsetDateTime" to "Instant")
        importMappings = mapOf("java.time.OffsetDateTime" to "java.time.Instant", "Instant" to "java.time.Instant")
        configOptions = mapOf(
            "configPackage" to "com.schippernaasttilde.contracts.$packageName.config",
            "interfaceOnly" to "true",
            "skipDefaultInterface" to "true",
            "useSpringBoot4" to "true",
            "useJackson3" to "true",
            "useTags" to "true",
            "openApiNullable" to "false",
            "documentationProvider" to "none",
            "annotationLibrary" to "none",
            "hideGenerationTimestamp" to "true",
        )
    }
}

sourceSets.main {
    java.srcDir(generateAvro)
    openApiTasks.forEach { task ->
        java.srcDir(task.flatMap { it.outputDir.dir("src/main/java") })
    }
}

// The app validates projections against the schema that packages/canvas-model tests against.
tasks.processResources {
    from("canvas-projection") { into("canvas-projection") }
}

// Generated code is not held to our warnings.
tasks.compileJava {
    options.compilerArgs = listOf("-parameters", "-Xlint:none")
}
