package com.preber.erpcommon.web.response;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@ControllerAdvice
public class ErpResponseAdvice implements ResponseBodyAdvice<ErpResponse<?>> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return ErpResponse.class.isAssignableFrom(returnType.getParameterType());
    }

    @Override
    public ErpResponse<?> beforeBodyWrite(
            ErpResponse<?> body,
            MethodParameter returnType,
            MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converterType,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body == null) {
            return null;
        }

        HttpStatusCode status = HttpStatusCode.valueOf(body.getStatus());
        response.setStatusCode(status);

        if (status.isSameCodeAs(HttpStatus.NO_CONTENT)) {
            return null;
        }

        return body;
    }
}
