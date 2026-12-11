plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.allopen")
    id("com.google.devtools.ksp")
    id("io.micronaut.application")
    id("com.gradleup.shadow")
    id("io.micronaut.aot")
}

version = "1.0.0"
group = "io.smileinspector.webhookservice"

val kotlinVersion = project.properties["kotlinVersion"]
val micronautVersion = project.properties["micronautVersion"]
val kotestVersion = project.properties["kotest.version"]
val testcontainersVersion = project.properties["kotest.testcontainers.version"]
val kotest5Version = project.properties["micronaut.kotest5.version"]
val coroutinesVersion = project.properties["coroutines.version"]
val newrelicVersion = project.properties["newrelic.version"]
val logstashLogbackVersion = project.properties["logstash-logback.version"]
val kotlinLoggingVersion = project.properties["kotlin-logging.version"]
val commonsCompressVersion = project.properties["commons-compress.version"]
val mockkVersion = project.properties["mockk.version"]

repositories {
    mavenCentral()
}

dependencies {
    ksp("io.micronaut:micronaut-http-validation")
    ksp("io.micronaut.openapi:micronaut-openapi")
    ksp("io.micronaut.security:micronaut-security-annotations")
    ksp("io.micronaut.serde:micronaut-serde-processor")
    implementation("com.newrelic.agent.java:newrelic-api:${newrelicVersion}")
    implementation("io.micronaut.aws:micronaut-aws-cloudwatch-logging")
    implementation("io.micronaut.aws:micronaut-aws-sdk-v2")
    implementation("io.micronaut:micronaut-retry")
    implementation("software.amazon.awssdk:dynamodb")
    implementation("software.amazon.awssdk:dynamodb-enhanced")
    implementation("software.amazon.awssdk:sqs")
    implementation("software.amazon.awssdk:cloudwatch")
    implementation("io.micronaut.kotlin:micronaut-kotlin-extension-functions")
    implementation("io.micronaut.kotlin:micronaut-kotlin-runtime")
    implementation("io.micronaut.security:micronaut-security")
    implementation("io.micronaut.security:micronaut-security-jwt")
    implementation("io.micronaut.serde:micronaut-serde-jackson")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect:${kotlinVersion}")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:${kotlinVersion}")
    implementation("io.micronaut.validation:micronaut-validation")
    implementation("jakarta.annotation:jakarta.annotation-api")
    implementation("jakarta.validation:jakarta.validation-api")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:${coroutinesVersion}")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactive:${coroutinesVersion}")
    implementation("net.logstash.logback:logstash-logback-encoder:${logstashLogbackVersion}")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-slf4j:${coroutinesVersion}")
    implementation("io.micronaut:micronaut-context-propagation")
    implementation("io.github.oshai:kotlin-logging-jvm:${kotlinLoggingVersion}")
    implementation("io.micronaut:micronaut-http-client")
    compileOnly("io.micronaut.openapi:micronaut-openapi-annotations")
    runtimeOnly("ch.qos.logback:logback-classic")
    runtimeOnly("org.yaml:snakeyaml")
    testImplementation("io.micronaut:micronaut-http-client")
    testImplementation("org.apache.commons:commons-compress:${commonsCompressVersion}")
    testImplementation("org.testcontainers:testcontainers-localstack:${testcontainersVersion}")
    testImplementation("io.kotest:kotest-runner-junit5:${kotestVersion}")
    testImplementation("io.kotest:kotest-assertions-core:${kotestVersion}")
    testImplementation("io.micronaut.test:micronaut-test-kotest5:${kotest5Version}")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${coroutinesVersion}")
    testImplementation("io.mockk:mockk:${mockkVersion}")
    aotPlugins(platform("io.micronaut.platform:micronaut-platform:${micronautVersion}"))
    aotPlugins("io.micronaut.security:micronaut-security-aot")
}

application {
    mainClass = "io.smileinspector.webhookservice.ApplicationKt"
}
java {
    sourceCompatibility = JavaVersion.toVersion("21")
}

graalvmNative.toolchainDetection = false

micronaut {
    runtime("netty")
    testRuntime("kotest5")
    processing {
        incremental(true)
        annotations("io.smileinspector.webhookservice.*")
    }
    aot {
        optimizeServiceLoading = false
        convertYamlToJava = false
        precomputeOperations = true
        cacheEnvironment = true
        optimizeClassLoading = true
        deduceEnvironment = true
        optimizeNetty = true
        replaceLogbackXml = false
        configurationProperties.put("micronaut.security.jwks.enabled", "false")
        configurationProperties.put("micronaut.security.openid-configuration.enabled", "false")
    }
}

tasks.named<io.micronaut.gradle.docker.NativeImageDockerfile>("dockerfileNative") {
    jdkVersion = "21"
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }

    // https://github.com/kotest/kotest/issues/3126
    systemProperty("kotest.framework.classpath.scanning.config.disable", true)
    systemProperty("kotest.framework.classpath.scanning.autoscan.disable", true)
    systemProperty("kotest.framework.config.fqn", "io.kotest.provided.ProjectConfig")

    outputs.upToDateWhen { false }
}
