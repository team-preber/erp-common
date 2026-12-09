plugins {
    `java-library`
}

group = "com.preber"
version = "0.0.1-SNAPSHOT"
description = "erp-common-web"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

val springBootBom = "org.springframework.boot:spring-boot-dependencies:4.2.0"

// springdoc은 boot BOM에서 관리되지 않으므로 버전을 명시적으로 관리
val springdocVersion = "3.2.1"

dependencies {
    api(platform(springBootBom))
    api("com.fasterxml.jackson.core:jackson-annotations")
    api("org.springframework.data:spring-data-commons")
    api("org.springframework:spring-webmvc")
    compileOnlyApi("jakarta.servlet:jakarta.servlet-api")

    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.slf4j:slf4j-api")
    // springdoc을 설정만 하도록 compileOnly로 주입
    compileOnly("org.springdoc:springdoc-openapi-starter-webmvc-api:${springdocVersion}")
    // 자동설정 테스트에서는 실제 클래스가 필요하므로 testImplementation으로 추가
    testImplementation("org.springdoc:springdoc-openapi-starter-webmvc-api:${springdocVersion}")
    compileOnly("org.projectlombok:lombok")
    annotationProcessor(platform(springBootBom))
    annotationProcessor("org.projectlombok:lombok")

    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testCompileOnly("org.projectlombok:lombok")
    testAnnotationProcessor(platform(springBootBom))
    testAnnotationProcessor("org.projectlombok:lombok")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
