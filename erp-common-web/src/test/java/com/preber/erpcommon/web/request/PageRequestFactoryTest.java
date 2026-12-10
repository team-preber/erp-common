package com.preber.erpcommon.web.request;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class PageRequestFactoryTest {

    @Test
    @DisplayName("page와 size를 생략하면 기본값 0과 10을 채운다")
    void usesDefaultsWhenPageAndSizeAreNull() {
        PageRequest result = PageRequestFactory.of(null, null, Sort.unsorted());

        assertThat(result.getPageNumber()).isEqualTo(PageRequestFactory.DEFAULT_PAGE).isZero();
        assertThat(result.getPageSize()).isEqualTo(PageRequestFactory.DEFAULT_SIZE).isEqualTo(10);
    }

    @Test
    @DisplayName("page와 size를 주면 그 값을 그대로 사용한다")
    void usesGivenPageAndSize() {
        PageRequest result = PageRequestFactory.of(3, 20, Sort.unsorted());

        assertThat(result.getPageNumber()).isEqualTo(3);
        assertThat(result.getPageSize()).isEqualTo(20);
    }

    @Test
    @DisplayName("page와 size 중 하나만 생략하면 생략한 값에만 기본값을 채운다")
    void fillsOnlyOmittedValue() {
        PageRequest pageOmitted = PageRequestFactory.of(null, 20, Sort.unsorted());
        PageRequest sizeOmitted = PageRequestFactory.of(3, null, Sort.unsorted());

        assertThat(pageOmitted.getPageNumber()).isZero();
        assertThat(pageOmitted.getPageSize()).isEqualTo(20);
        assertThat(sizeOmitted.getPageNumber()).isEqualTo(3);
        assertThat(sizeOmitted.getPageSize()).isEqualTo(10);
    }

    @Test
    @DisplayName("넘긴 정렬 조건을 그대로 유지한다")
    void keepsGivenSort() {
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"));

        PageRequest result = PageRequestFactory.of(null, null, sort);

        assertThat(result.getSort()).isEqualTo(sort);
    }
}
