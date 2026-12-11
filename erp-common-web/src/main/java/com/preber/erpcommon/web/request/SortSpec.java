package com.preber.erpcommon.web.request;

import java.util.Objects;
import org.springframework.data.domain.Sort;

/** 검증이 끝난 허용 정렬 필드와 방향을 전달.
 * 실제 정렬식은 Repository 구현이 만든다.
 **/
public record SortSpec<E extends Enum<E> & SortField>(
        E field,
        Sort.Direction direction
) {

    public SortSpec { // Null
        Objects.requireNonNull(field, "정렬 필드는 필수입니다.");
        Objects.requireNonNull(direction, "정렬 방향은 필수입니다.");
    }

    public boolean isAscending() {
        return direction.isAscending();
    }
}
