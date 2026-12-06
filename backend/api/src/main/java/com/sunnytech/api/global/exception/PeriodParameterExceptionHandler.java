package com.sunnytech.api.global.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// These two read APIs use INVALID_PERIOD for missing or malformed request parameters.
@RestControllerAdvice(basePackages = {"com.sunnytech.api.generation", "com.sunnytech.api.revenue"})
class PeriodParameterExceptionHandler {
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ExceptionHandler({
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  ErrorResponse invalidPeriod() {
    return new ErrorResponse(ErrorCode.INVALID_PERIOD.name());
  }
}
