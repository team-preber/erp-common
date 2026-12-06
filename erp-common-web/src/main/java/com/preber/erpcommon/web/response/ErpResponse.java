package com.preber.erpcommon.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.validation.FieldError;

import java.util.List;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ErpResponse<T> {

    private final int status;
    private final String code;
    private final String message;
    private final T data;

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final List<FieldErrorResponse> errors;

    public static <T> ErpResponse<T> ok(T data) {
        return success(HttpStatus.OK, data);
    }

    public static <T> ErpResponse<T> created(T data) {
        return success(HttpStatus.CREATED, data);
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
