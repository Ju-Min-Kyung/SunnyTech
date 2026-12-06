package com.sunnytech.api.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  INVALID_PERIOD(HttpStatus.BAD_REQUEST),
  PLANT_NOT_FOUND(HttpStatus.NOT_FOUND);

  private final HttpStatus status;

  ErrorCode(HttpStatus status) {
    this.status = status;
  }

  public HttpStatus status() {
    return status;
  }
}
