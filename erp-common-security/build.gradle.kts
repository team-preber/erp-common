plugins {
    `java-library`
    `java-test-fixtures`
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }
repositories { mavenCentral() }

val springBootBom = "org.springframework.boot:spring-boot-dependencies:4.2.0"

dependencies {
    api(platform(springBootBom))
    api(project(":erp-common-web"))
    api("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")

    implementation("tools.jackson.core:jackson-databind")   // 버전은 Boot BOM이 관리

    compileOnly("org.projectlombok:lombok")
    annotationProcessor(platform(springBootBom))
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    // tomcat을 통해 테스트 통신 테스트
    testImplementation("org.springframework.boot:spring-boot-starter-tomcat")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}



tasks.withType<Test> { useJUnitPlatform() }
