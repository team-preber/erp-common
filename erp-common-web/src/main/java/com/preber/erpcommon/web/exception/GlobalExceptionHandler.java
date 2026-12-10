package com.preber.erpcommon.web.exception;

import com.preber.erpcommon.web.response.ErpResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ErpResponse<Void> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        HttpStatusCode status = errorCode.getStatus();
        String exceptionType = exception.getClass().getSimpleName();

        if (status.is5xxServerError()) {
            log.error("[{}] code={} status={}", exceptionType, errorCode.getCode(), status.value(), exception);
        } else {
            log.warn("[{}] code={} status={}", exceptionType, errorCode.getCode(), status.value(), exception);
        }

        return ErpResponse.failure(errorCode);
    }

    @ExceptionHandler(BindException.class)
    public ErpResponse<Void> handleValidationException(BindException exception) {
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .map(ErpResponse.FieldErrorResponse::from)
                .toList();

        return ErpResponse.failure(CommonErrorCode.INVALID_INPUT_VALUE, errors);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            TypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    public ErpResponse<Void> handleInvalidInput() {
        return ErpResponse.failure(CommonErrorCode.INVALID_INPUT_VALUE);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ErpResponse<Void> handleMethodValidation(HandlerMethodValidationException exception) {
        if (exception.isForReturnValue()) {
            log.error("Spring MVC 응답 검증에 실패했습니다.", exception);
            return ErpResponse.failure(CommonErrorCode.INTERNAL_SERVER_ERROR);
        }

        return ErpResponse.failure(CommonErrorCode.INVALID_INPUT_VALUE);
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ErpResponse<Void> handleNotFound() {
        return ErpResponse.failure(CommonErrorCode.NOT_FOUND);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ErpResponse<Void> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException exception, HttpServletResponse response) {
        String allow = exception.getHeaders().getFirst(HttpHeaders.ALLOW);
        if (allow != null) {
            response.setHeader(HttpHeaders.ALLOW, allow);
        }
        return ErpResponse.failure(CommonErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ErpResponse<Void> handleNotAcceptable() {
        return ErpResponse.failure(CommonErrorCode.NOT_ACCEPTABLE);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ErpResponse<Void> handleUploadSizeExceeded() {
        return ErpResponse.failure(CommonErrorCode.REQUEST_TOO_LARGE);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ErpResponse<Void> handleUnsupportedMediaType() {
        return ErpResponse.failure(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler(Exception.class)
    public ErpResponse<Void> handleException(Exception exception, HttpServletResponse response) {
        if (response.isCommitted() || exception instanceof AsyncRequestNotUsableException) {
            return null;
        }

        log.error("처리되지 않은 예외가 발생했습니다.", exception);
        return ErpResponse.failure(CommonErrorCode.INTERNAL_SERVER_ERROR);
    }
}
