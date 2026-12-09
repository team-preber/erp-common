package com.preber.erpcommon.testsupport.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Import(PostgresContainerConfig.class)
class PostgresContainerConfigTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
