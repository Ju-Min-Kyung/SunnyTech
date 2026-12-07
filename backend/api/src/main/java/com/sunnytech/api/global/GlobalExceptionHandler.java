package com.sunnytech.api.global;

import com.sunnytech.api.global.exception.BusinessException;
import com.sunnytech.api.global.exception.ErrorCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class GlobalExceptionHandler {
  @ExceptionHandler(BusinessException.class)
  ResponseEntity<ErrorResponse> handleBusinessException(BusinessException exception) {
    return response(exception.errorCode());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ErrorResponse> handleUnreadableRequest() {
    return response(ErrorCode.INVALID_REQUEST);
  }

  private ResponseEntity<ErrorResponse> response(ErrorCode code) {
    return ResponseEntity.status(code.status())
        .body(new ErrorResponse(code.name(), code.message()));
  }
}
