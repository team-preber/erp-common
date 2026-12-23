package com.preber.erpcommon.testapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockService {

    private final JdbcTemplate jdbc;

    public StockService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void receive(String memo) {
        jdbc.update("INSERT INTO test_stocks (memo) VALUES (?)", memo);
    }

    // 실제 업무 서비스처럼 변경을 시작한 뒤 거절한다. 예외가 이 경계를 지나면 트랜잭션은 rollback-only가 된다.
    @Transactional
    public void receiveThenReject(String memo) {
        receive(memo);
        throw new RejectedException("창고가 없습니다.");
    }

    public static class RejectedException extends RuntimeException {
        public RejectedException(String message) {
            super(message);
        }
    }
}
