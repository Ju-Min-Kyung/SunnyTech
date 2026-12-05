package com.sunnytech.api.generation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

record GenerationResponse(
    long plantId,
    LocalDate from,
    LocalDate to,
    Granularity granularity,
    String unit,
    String dataType,
    String dataStatus,
    LocalDate dataAsOf,
    BigDecimal totalGenerationKwh,
    List<Item> items) {
  record Item(String period, BigDecimal generationKwh, String dataStatus) {}
}
