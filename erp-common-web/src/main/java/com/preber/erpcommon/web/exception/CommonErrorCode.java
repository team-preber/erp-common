  package com.preber.erpcommon.web.exception;

  import lombok.Getter;
  import lombok.RequiredArgsConstructor;
  import org.springframework.http.HttpStatus;

  @Getter
  @RequiredArgsConstructor
  public enum CommonErrorCode implements ErrorCode {
      INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE", "잘못된 입력 값입니다."),
      NOT_FOUND(HttpStatus.NOT_FOUND, "NOT_FOUND", "요청한 리소스를 찾을 수 없습니다."),
      METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "지원하지 않는 HTTP 메서드입니다."),
      NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", "지원하지 않는 응답 형식입니다."),
      REQUEST_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "REQUEST_TOO_LARGE", "요청 크기가 허용 한도를 초과했습니다."),
      UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "지원하지 않는 요청 형식입니다."),
      SORT_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "SORT_NOT_ALLOWED", "지원하지 않는 정렬 조건입니다."),
      INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "서버 오류가 발생했습니다.");

      private final HttpStatus status;
      private final String code;
      private final String message;
  }
