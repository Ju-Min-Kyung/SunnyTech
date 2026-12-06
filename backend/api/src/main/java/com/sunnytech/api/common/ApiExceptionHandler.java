package com.sunnytech.api.common;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {
  @ExceptionHandler(ApiException.class)
  ResponseEntity<ApiError> handleApiException(ApiException exception) {
    return ResponseEntity.status(exception.status())
        .body(new ApiError(exception.code(), exception.getMessage()));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> handleUnreadableRequest() {
    return ResponseEntity.badRequest()
        .body(new ApiError("INVALID_REQUEST", "요청 JSON 형식을 확인해 주세요."));
  }

  record ApiError(String code, String message) {}
}
