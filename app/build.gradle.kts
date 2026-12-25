plugins {
    id("collab.java-conventions")
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.jib)
}

dependencies {
    implementation(project(":contracts"))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")

    implementation("org.springframework.modulith:spring-modulith-starter-jdbc")
    implementation("org.springframework.modulith:spring-modulith-events-kafka")
    implementation("org.springframework.modulith:spring-modulith-starter-namastack")
    implementation("org.springframework.modulith:spring-modulith-starter-insight")

    implementation("org.jmolecules:jmolecules-ddd")
    implementation("org.jmolecules:jmolecules-hexagonal-architecture")

    implementation(libs.vavr)
    implementation(libs.transactional.either)
    implementation(libs.kafka.avro.serializer) {
        // Confluent's own build of the client; Spring Boot manages the Apache one.
        exclude(group = "org.apache.kafka", module = "kafka-clients")
    }
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstruct.processor)

    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-kafka")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.jmolecules.integrations:jmolecules-archunit")
    testImplementation(libs.archunit.junit5)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Amapstruct.defaultComponentModel=spring")
}

// Built from deploy/images/app-base: the Java runtime plus vips and fonts, which the worker needs.
val baseImage = providers.gradleProperty("collab.baseImage").orElse("docker://collab-app-base:local")
val imageTag = providers.gradleProperty("collab.imageTag").orElse("local")

jib {
    from { image = baseImage.get() }
    to { image = "collab-app:${imageTag.get()}" }
    container {
        ports = listOf("8080", "8081")
        user = "10001:10001"
        jvmFlags = listOf("-XX:MaxRAMPercentage=75")
        creationTime = "USE_CURRENT_TIMESTAMP"
    }
}

tasks.matching { it.name.startsWith("jib") }.configureEach {
    notCompatibleWithConfigurationCache("Jib reads the project while it runs")
}
