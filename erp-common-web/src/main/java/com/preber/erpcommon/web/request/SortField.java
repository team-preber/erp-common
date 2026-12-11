package com.preber.erpcommon.web.request;

/**
 * 목록 API가 허용하는 정렬 필드. 서비스마다 enum으로 구현한다.
 * 정렬식과 페이지 순서를 고정할 보조 키(id 등)는 쿼리를 만드는 Repository 구현이 정한다.
 */
public interface SortField {

    /** 요청 파라미터 sort에 쓰는 필드 이름 */
    String sortKey();
}
