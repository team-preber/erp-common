package com.preber.erpcommon.web.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.json.JsonContent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Boot가 만든 JsonMapper에 서울 시간대 일시 직렬화가 적용되는지 검증한다.
 */
class ErpJacksonAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, ErpJacksonAutoConfiguration.class));

    record Timestamped(Instant createdAt) {
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "서울 시간대 변환, 2026-12-10T03:00:00Z, 2026-12-10T12:00:00+09:00",
            "날짜 경계 변환, 2026-12-09T23:00:00Z, 2026-12-10T08:00:00+09:00",
            "나노초 정밀도 보존, 2026-12-10T03:00:00.123456789Z, 2026-12-10T12:00:00.123456789+09:00",
            "과거 서머타임 기간, 1988-07-01T00:00:00Z, 1988-07-01T10:00:00+10:00",
            "과거 초 단위 오프셋 기간, 1900-01-01T00:00:00Z, 1900-01-01T08:27:52+08:27:52"
    })
    @DisplayName("일시를 서울 현지 시각과 해당 시점의 오프셋으로 직렬화한다")
    void writeInstantWithSeoulOffset(String description, Instant input, String expected) {
        runner.run(context -> {
            JsonMapper mapper = context.getBean(JsonMapper.class);

            String json = mapper.writeValueAsString(new Timestamped(input));

            assertThat(new JsonContent(json)).extractingPath("$.createdAt").isEqualTo(expected);
        });
    }

    @Test
    @DisplayName("요청의 Z와 +09:00 일시를 같은 순간으로 읽는다")
    void readAnyOffsetAsSameInstant() {
        runner.run(context -> {
            JsonMapper mapper = context.getBean(JsonMapper.class);

            Instant fromUtc = readCreatedAt(mapper, "2026-12-09T23:00:00Z");
            Instant fromSeoul = readCreatedAt(mapper, "2026-12-10T08:00:00+09:00");

            assertThat(fromUtc).isEqualTo(Instant.parse("2026-12-09T23:00:00Z"));
            assertThat(fromSeoul).isEqualTo(fromUtc);
        });
    }

    @Test
    @DisplayName("직렬화한 일시를 다시 읽으면 같은 순간이다")
    void roundTrip() {
        runner.run(context -> {
            JsonMapper mapper = context.getBean(JsonMapper.class);
            Instant original = Instant.parse("2026-12-09T23:00:00.5Z");

            String json = mapper.writeValueAsString(new Timestamped(original));
            Instant read = mapper.readValue(json, Timestamped.class).createdAt();

            assertThat(read).isEqualTo(original);
        });
    }

    private static Instant readCreatedAt(JsonMapper mapper, String createdAt) {
        String json = """
                {"createdAt": "%s"}
                """.formatted(createdAt);
        return mapper.readValue(json, Timestamped.class).createdAt();
    }
}
