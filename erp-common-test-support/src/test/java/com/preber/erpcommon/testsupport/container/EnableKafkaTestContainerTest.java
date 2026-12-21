package com.preber.erpcommon.testsupport.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.kafka.KafkaContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnablePostgresTestContainer
@EnableKafkaTestContainer
class EnableKafkaTestContainerTest {

    @Autowired
    private KafkaContainer kafkaContainer;

    @Autowired
    private KafkaConnectionDetails connectionDetails;

    @Test
    @DisplayName("어노테이션만으로 Kafka 컨테이너가 등록되고 실행된다")
    void registerContainerByAnnotation() {
        assertThat(kafkaContainer.isRunning()).isTrue();
    }

    @Test
    @DisplayName("Kafka 연결 정보가 컨테이너 주소로 설정된다")
    void connectContainerKafka() {
        assertThat(connectionDetails.getBootstrapServers()).containsExactly(kafkaContainer.getBootstrapServers());
    }
}
