package com.preber.erpcommon.testsupport.container;

import org.testcontainers.utility.DockerImageName;

// 컨테이너들의 이미지 버전을 모아 관리하는 클래스
public final class ContainerImages {

    // RDS 마이너 버전 확정 후 17.X 버전으로 고정
    public static final DockerImageName POSTGRES = DockerImageName.parse("postgres:17");

    public static final DockerImageName KAFKA = DockerImageName.parse("apache/kafka-native:4.4.0");
  
    public static final DockerImageName REDIS = DockerImageName.parse("redis:8.2.13");

    private ContainerImages() {

    }
}
