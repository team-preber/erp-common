package com.preber.erpcommon.testapp;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * 서비스처럼 공통 모듈 밖의 패키지에 둔다. 공통 엔티티와 리포지토리는 자동설정으로만 스캔돼야 한다.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
public class SagaTestApplication {
}
