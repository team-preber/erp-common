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

// QueryDSL은 boot BOM에서 관리되지 않는다. Hibernate 7을 지원하는 OpenFeign 포크를 쓰며, 서비스는 이 모듈로 버전을 맞춘다.
// 서비스의 querydsl-apt는 annotationProcessor라 전이되지 않으므로, 서비스에서 아래 aptVersion과 같은 버전을 직접 선언한다.
// 패치 버전이 모듈마다 따로 나오므로 각 모듈의 최신 버전을 쓴다(jpa 7.8.2는 core 7.8.1, apt는 7.8이 최신).
val querydslJpaVersion = "7.8.2"

dependencies {
    api(platform(springBootBom))
    api("io.github.openfeign.querydsl:querydsl-jpa:$querydslJpaVersion")

    implementation("org.springframework.boot:spring-boot-autoconfigure")
    // JPA는 서비스의 data-jpa starter가 가져오므로 설정에 필요한 만큼만 compileOnly로 둔다.
    compileOnly("jakarta.persistence:jakarta.persistence-api")
    compileOnly("org.springframework:spring-orm")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("jakarta.persistence:jakarta.persistence-api")
    testImplementation("org.springframework:spring-orm")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
