-- 서비스는 이 파일을 자기 Flyway 마이그레이션(V{다음 번호}__create_inbox_events.sql)으로 복사한다.
CREATE TABLE inbox_events (
    consumer_name VARCHAR(100) NOT NULL,
    event_id UUID NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (consumer_name, event_id)
);

CREATE INDEX idx_inbox_processed_at
    ON inbox_events (processed_at);
