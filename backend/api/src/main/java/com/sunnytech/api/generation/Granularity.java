package com.sunnytech.api.generation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

enum Granularity {
  TOTAL(""),
  HOURLY(" GROUP BY hour_at"),
  DAILY(" GROUP BY CAST(hour_at AS DATE)"),
  MONTHLY(" GROUP BY YEAR(hour_at), MONTH(hour_at)");

  final String grouping;

  Granularity(String grouping) {
    this.grouping = grouping;
  }

  LocalDate limit(LocalDate from) {
    return switch (this) {
      case HOURLY -> from.plusDays(31);
      case DAILY -> from.plusYears(1);
      case MONTHLY, TOTAL -> from.plusYears(5);
    };
  }

  LocalDateTime next(LocalDateTime start) {
    return switch (this) {
      case HOURLY -> start.plusHours(1);
      case DAILY -> start.plusDays(1);
      case MONTHLY -> start.withDayOfMonth(1).plusMonths(1);
      case TOTAL -> throw new IllegalStateException("TOTAL has no series");
    };
  }

  String period(LocalDateTime start) {
    return switch (this) {
      case TOTAL -> "";
      case MONTHLY -> YearMonth.from(start).toString();
      case DAILY -> start.toLocalDate().toString();
      case HOURLY ->
          start.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    };
  }
}
