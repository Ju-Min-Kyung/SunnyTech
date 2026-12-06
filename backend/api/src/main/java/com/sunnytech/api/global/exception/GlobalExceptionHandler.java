package com.sunnytech.api.global.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class GlobalExceptionHandler {
  @ExceptionHandler(CustomException.class)
  ResponseEntity<ErrorResponse> handleCustomException(CustomException e) {
    ErrorCode code = e.errorCode();
    return ResponseEntity.status(code.status()).body(new ErrorResponse(code.name()));
  }
}
