package com.sunnytech.api.global;

import com.fasterxml.jackson.annotation.JsonInclude;

record ErrorResponse(String code, @JsonInclude(JsonInclude.Include.NON_NULL) String message) {}
