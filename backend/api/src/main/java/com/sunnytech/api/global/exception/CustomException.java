package com.sunnytech.api.global.exception;

public class CustomException extends RuntimeException {
  private final ErrorCode errorCode;

  public CustomException(ErrorCode errorCode) {
    super(errorCode.name());
    this.errorCode = errorCode;
  }

  ErrorCode errorCode() {
    return errorCode;
  }
}
