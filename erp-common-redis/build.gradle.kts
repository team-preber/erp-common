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
    // @DistributedLock 적용. 서비스에 AspectJ 자동 프록시도 함께 켜진다.
    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    // 락 예외 처리기에만 필요하므로 compileOnly. 웹 서비스가 선언한 erp-common-web을 사용한다.
    compileOnly(project(":erp-common-web"))
    // 락 지표에만 필요하므로 compileOnly. Actuator를 쓰는 서비스에서만 지표를 등록한다.
    compileOnly("io.micrometer:micrometer-core")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation(project(":erp-common-web"))
    testImplementation(project(":erp-common-test-support"))
    testImplementation("org.springframework.boot:spring-boot-micrometer-metrics")
    testImplementation("io.micrometer:micrometer-registry-prometheus")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// 테스트의 SpEL 락 키가 파라미터 이름을 읽는다. 서비스는 Spring Boot 플러그인이 같은 옵션을 켠다.
tasks.compileTestJava {
    options.compilerArgs.add("-parameters")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
