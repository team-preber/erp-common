package com.preber.erpcommon.web.request;

import com.preber.erpcommon.web.exception.CommonErrorCode;
import com.preber.erpcommon.web.exception.CommonException;
import java.util.Arrays;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Sort;

/**
 * 정렬 파라미터를 검증하고 파싱.
 * 요청 파라미터 sort("필드,asc|desc")를 허용 정렬 필드 enum과 방향(SortSpec)으로 바꾼다.
 * 방향을 생략하면 asc, sort를 생략하면 기본 필드의 asc다.
 * 같은 파라미터를 여러 번 보내면 쉼표로 이어 붙어 들어오므로 형식 오류가 된다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SortParser {

    public static <E extends Enum<E> & SortField> SortSpec<E> parse(String sort, Class<E> fieldType, E defaultField) {
        if (sort == null || sort.isBlank()) {
            return new SortSpec<>(defaultField, Sort.Direction.ASC);
        }
        String[] parts = sort.split(",", -1);
        if (parts.length > 2) {
            throw notAllowed();
        }
        E field = fieldOf(parts[0].strip(), fieldType);
        return new SortSpec<>(field, directionOf(parts));
    }

    private static <E extends Enum<E> & SortField> E fieldOf(String sortKey, Class<E> fieldType) {
        return Arrays.stream(fieldType.getEnumConstants())
                .filter(field -> field.sortKey().equals(sortKey))
                .findFirst()
                .orElseThrow(SortParser::notAllowed);
    }

    private static Sort.Direction directionOf(String[] parts) {
        if (parts.length == 1) {
            return Sort.Direction.ASC;
        }
        return Sort.Direction.fromOptionalString(parts[1].strip()).orElseThrow(SortParser::notAllowed);
    }

    private static CommonException notAllowed() {
        return new CommonException(CommonErrorCode.SORT_NOT_ALLOWED);
    }
}
