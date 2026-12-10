package com.sunnytech.api.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  INVALID_PERIOD(HttpStatus.BAD_REQUEST),
  PLANT_NOT_FOUND(HttpStatus.NOT_FOUND),
  TRADING_SUSPENDED(HttpStatus.CONFLICT),
  ALREADY_ISSUED(HttpStatus.CONFLICT),
  VALUATION_UNAVAILABLE(HttpStatus.CONFLICT),
  INVALID_PLANT_VALUE(HttpStatus.CONFLICT),
  ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND),
  INVALID_EMAIL(HttpStatus.BAD_REQUEST, "유효한 이메일 주소를 입력해 주세요."),
  INVALID_PASSWORD(HttpStatus.BAD_REQUEST, "비밀번호는 영문, 숫자, 특수문자를 각각 하나 이상 포함한 8~20자여야 합니다."),
  INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 JSON 형식을 확인해 주세요."),
  EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입된 이메일입니다.");

  private final HttpStatus status;
  private final String message;

  ErrorCode(HttpStatus status) {
    this(status, null);
  }

  ErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  public HttpStatus status() {
    return status;
  }

  public String message() {
    return message;
  }
}
