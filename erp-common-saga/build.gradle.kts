plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

val springBootBom = "org.springframework.boot:spring-boot-dependencies:4.2.0"

dependencies {
    api(platform(springBootBom))
    api(project(":erp-common-kafka"))
    api(project(":erp-common-web"))
    api("org.springframework.boot:spring-boot-starter-data-jpa")

    implementation("org.springframework.boot:spring-boot-starter-jackson")

    compileOnly("org.projectlombok:lombok")
    annotationProcessor(platform(springBootBom))
    annotationProcessor("org.projectlombok:lombok")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(project(":erp-common-test-support"))
    // PO 입고 흐름을 세 모듈로 함께 검증한다.
    testImplementation(project(":erp-common-outbox"))
    testImplementation(project(":erp-common-inbox"))
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
