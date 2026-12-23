package com.preber.erpcommon.web.response;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.validation.FieldError;

import java.util.List;

@Getter
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ErpResponse<T> {

    private final int status;
    private final String code;
    private final String message;
    private final T data;

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final List<FieldErrorResponse> errors;

    // 다른 서비스가 보낸 JSON을 ErpResponse 객체로 바꿀 때 Jackson이 호출
    @JsonCreator
    private ErpResponse(@JsonProperty("status") int status,
                        @JsonProperty("code") String code,
                        @JsonProperty("message") String message,
                        @JsonProperty("data") T data,
                        @JsonProperty("errors") List<FieldErrorResponse> errors) {
        this.status = status;
        this.code = code;
        this.message = message;
        this.data = data;
        // 성공 응답에는 errors가 빠지므로(NON_EMPTY) 읽을 때 빈 목록으로 맞춘다.
        this.errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public static <T> ErpResponse<T> ok(T data) {
        return success(HttpStatus.OK, data);
    }

    public static <T> ErpResponse<T> created(T data) {
        return success(HttpStatus.CREATED, data);
    }

    // 요청을 접수했고 처리는 나중에 끝난다. 결과는 조회 API로 확인한다.
    public static <T> ErpResponse<T> accepted(T data) {
        return success(HttpStatus.ACCEPTED, data);
    }

    public static ErpResponse<Void> noContent() {
        return success(HttpStatus.NO_CONTENT, null);
    }

    private static <T> ErpResponse<T> success(HttpStatus status, T data) {
        return new ErpResponse<>(status.value(), null, null, data, List.of());
    }

    public static ErpResponse<Void> failure(ErrorCode errorCode) {
        return failure(errorCode, List.of());
    }

    public static ErpResponse<Void> failure(ErrorCode errorCode, List<FieldErrorResponse> errors) {
        return failure(errorCode.getStatus(), errorCode, errors);
    }

    public static ErpResponse<Void> failure(HttpStatusCode status, ErrorCode errorCode) {
        return failure(status, errorCode, List.of());
    }

    private static ErpResponse<Void> failure(HttpStatusCode status, ErrorCode errorCode, List<FieldErrorResponse> errors) {
        return new ErpResponse<>(status.value(), errorCode.getCode(), errorCode.getMessage(), null, List.copyOf(errors));
    }

    public record FieldErrorResponse(String field, String reason) {

        public static FieldErrorResponse from(FieldError error) {
            return new FieldErrorResponse(error.getField(), error.getDefaultMessage());
        }
    }
}
