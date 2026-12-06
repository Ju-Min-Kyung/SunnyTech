package com.sunnytech.api.generation;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
}
