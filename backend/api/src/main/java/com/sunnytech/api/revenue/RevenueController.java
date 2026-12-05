package com.sunnytech.api.revenue;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
class RevenueController {
  private final RevenueQuery query;

  RevenueController(RevenueQuery query) {
    this.query = query;
  }

  @GetMapping("/api/v1/plants/{plantId}/revenue")
  RevenueResponse revenue(
      @PathVariable("plantId") long plantId,
      @RequestParam("fromMonth") String fromMonth,
      @RequestParam("toMonth") String toMonth) {
    YearMonth from = YearMonth.parse(fromMonth);
    YearMonth to = YearMonth.parse(toMonth);
    if (plantId <= 0 || from.getYear() < 1000 || to.getYear() > 9999 || !from.isBefore(to)) {
      throw new InvalidRevenuePeriod();
    }
    return query.read(plantId, from, to);
  }

  @ExceptionHandler({
    InvalidRevenuePeriod.class,
    DateTimeParseException.class,
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<Map<String, String>> invalidPeriod() {
    return ResponseEntity.badRequest().body(Map.of("code", "INVALID_PERIOD"));
  }

  @ExceptionHandler(EmptyResultDataAccessException.class)
  ResponseEntity<Map<String, String>> unknownPlant() {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("code", "PLANT_NOT_FOUND"));
  }

  private static final class InvalidRevenuePeriod extends RuntimeException {}
}
