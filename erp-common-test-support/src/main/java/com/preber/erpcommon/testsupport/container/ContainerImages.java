package com.preber.erpcommon.testsupport.container;

import org.testcontainers.utility.DockerImageName;

// 컨테이너들의 이미지 버전을 모아 관리하는 클래스
public final class ContainerImages {

    public static final DockerImageName POSTGRES = DockerImageName.parse("postgres:17");

    private ContainerImages() {

    }
}
