package com.sunnytech.api.generation;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
class GenerationController {
  private final GenerationQuery query;

  GenerationController(GenerationQuery query) {
    this.query = query;
  }

  @GetMapping("/api/v1/plants/{plantId}/generation")
  GenerationResponse generation(
      @PathVariable("plantId") long plantId,
      @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(name = "granularity", defaultValue = "TOTAL") Granularity granularity) {
    return query.read(plantId, from, to, granularity);
  }

  @ExceptionHandler({
    InvalidPeriod.class,
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<Map<String, String>> invalidPeriod() {
    return ResponseEntity.badRequest().body(Map.of("code", "INVALID_PERIOD"));
  }

  @ExceptionHandler(PlantNotFound.class)
  ResponseEntity<Map<String, String>> unknownPlant() {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("code", "PLANT_NOT_FOUND"));
  }
}
