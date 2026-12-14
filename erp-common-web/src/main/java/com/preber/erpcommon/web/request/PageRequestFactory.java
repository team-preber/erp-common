package com.preber.erpcommon.web.request;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PageRequestFactory {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 10;

    /** 정렬 없는 페이지 요청. 정렬은 SortSpec으로 Repository 구현에 따로 넘길 때 쓴다. */
    public static PageRequest of(Integer page, Integer size) {
        return of(page, size, Sort.unsorted());
    }

    /** page, size가 생략(null)되면 기본값을 채운다. 값 범위 검증은 요청 DTO의 @Valid가 맡는다. */
    public static PageRequest of(Integer page, Integer size, Sort sort) {
        return PageRequest.of(
                page == null ? DEFAULT_PAGE : page,
                size == null ? DEFAULT_SIZE : size,
                sort);
    }
}
