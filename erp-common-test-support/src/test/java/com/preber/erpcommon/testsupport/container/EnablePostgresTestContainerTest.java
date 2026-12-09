package com.preber.erpcommon.testsupport.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnablePostgresTestContainer
class EnablePostgresTestContainerTest {

    @Autowired
    private PostgreSQLContainer postgresContainer;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("어노테이션만으로 PostgreSQL 컨테이너가 등록되고 실행된다")
    void registerContainerByAnnotation() {
        assertThat(postgresContainer.isRunning()).isTrue();
    }

    @Test
    @DisplayName("컨테이너 DB에 연결된다")
    void connectContainerDataBase() {
        Integer result = jdbcTemplate.queryForObject("select 1", Integer.class);

        assertThat(result).isEqualTo(1);
    }

    @Test
    @DisplayName("운영과 같은 메이저 버전을 사용한다(버전 검증)")
    void useSameVersionWithProd() {
        String version = jdbcTemplate.queryForObject("show server_version", String.class);

        assertThat(version).startsWith("17");
    }
}
