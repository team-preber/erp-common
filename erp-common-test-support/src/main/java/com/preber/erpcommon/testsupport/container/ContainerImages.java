package com.preber.erpcommon.testsupport.container;

import org.testcontainers.utility.DockerImageName;

// 컨테이너들의 이미지 버전을 모아 관리하는 클래스
public final class ContainerImages {

    // RDS 마이너 버전 확정 후 17.X 버전으로 고정
    public static final DockerImageName POSTGRES = DockerImageName.parse("postgres:17");

    // TODO: 시작이 빠른 GraalVM 네이티브 이미지. 운영 Kafka 버전 확정 후 같은 버전으로 맞춘다.
    public static final DockerImageName KAFKA = DockerImageName.parse("apache/kafka-native:4.4.0");

    private ContainerImages() {

    }
}
