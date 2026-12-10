package com.preber.erpcommon.web.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.web.exception.BusinessException;
import com.preber.erpcommon.web.exception.CommonErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;

class SortParserTest {

    @ParameterizedTest(name = "sort=\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("sort를 생략하면 기본 필드 오름차순으로 정렬한다")
    void usesDefaultFieldWhenSortIsBlank(String sort) {
        SortSpec<TestSortField> result = SortParser.parse(sort, TestSortField.class, TestSortField.NAME);

        assertThat(result).isEqualTo(new SortSpec<>(TestSortField.NAME, Sort.Direction.ASC));
    }

    @Test
    @DisplayName("API 필드 이름과 방향을 허용 필드와 방향으로 바꾼다")
    void convertsApiNameAndDirection() {
        SortSpec<TestSortField> result = SortParser.parse(" createdAt , DESC ", TestSortField.class, TestSortField.NAME);

        assertThat(result).isEqualTo(new SortSpec<>(TestSortField.CREATED_AT, Sort.Direction.DESC));
    }

    @Test
    @DisplayName("방향을 생략하면 오름차순으로 정렬한다")
    void usesAscendingWhenDirectionIsOmitted() {
        SortSpec<TestSortField> result = SortParser.parse("createdAt", TestSortField.class, TestSortField.NAME);

        assertThat(result).isEqualTo(new SortSpec<>(TestSortField.CREATED_AT, Sort.Direction.ASC));
    }

    @ParameterizedTest(name = "sort=\"{0}\"")
    @ValueSource(strings = {"unknown", "CREATED_AT", "name,up", "name,", "name,asc,id", "name,asc,createdAt,desc"})
    @DisplayName("허용하지 않는 필드, 방향 또는 여러 개의 정렬은 SORT_NOT_ALLOWED로 거절한다")
    void rejectsInvalidSort(String sort) {
        assertThatThrownBy(() -> SortParser.parse(sort, TestSortField.class, TestSortField.NAME))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(CommonErrorCode.SORT_NOT_ALLOWED);
    }

    private enum TestSortField implements SortField {
        NAME("name"),
        CREATED_AT("createdAt");

        private final String sortKey;

        TestSortField(String sortKey) {
            this.sortKey = sortKey;
        }

        @Override
        public String sortKey() {
            return sortKey;
        }
    }
}
