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
val redissonVersion = "4.9.0"

dependencies {
    api(platform(springBootBom))
    api("org.springframework.boot:spring-boot-starter-data-redis")
    api("org.springframework.boot:spring-boot-starter-cache")
    api("tools.jackson.core:jackson-databind")
    implementation("org.redisson:redisson:$redissonVersion")
    // 락 예외 처리기에만 필요하므로 compileOnly. 웹 서비스가 선언한 erp-common-web을 사용한다.
    compileOnly(project(":erp-common-web"))

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation(project(":erp-common-web"))
    testImplementation(project(":erp-common-test-support"))
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
