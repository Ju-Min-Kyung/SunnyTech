package com.sunnytech.api.generation;

import com.sunnytech.api.global.exception.CustomException;
import com.sunnytech.api.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class GenerationQuery {
  private final JdbcTemplate jdbc;

  GenerationQuery(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private record Bucket(LocalDateTime latest, long hours, BigDecimal kwh) {}

  @Transactional(readOnly = true)
  public GenerationResponse read(
      long plantId, LocalDate from, LocalDate to, Granularity granularity) {
    if (plantId <= 0
        || from.getYear() < 1000
        || to.getYear() > 9999
        || !from.isBefore(to)
        || to.isAfter(granularity.limit(from))) {
      throw new CustomException(ErrorCode.INVALID_PERIOD);
    }
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM plant WHERE id = ?)", Boolean.class, plantId))) {
      throw new CustomException(ErrorCode.PLANT_NOT_FOUND);
    }
    var start = from.atStartOfDay();
    var end = to.atStartOfDay();
    // The importer stores KST interval starts in MySQL DATETIME.
    var sql =
        """
        SELECT MAX(hour_at) AS latest, COUNT(*) AS hours_known, SUM(generation_kwh) AS kwh
          FROM generation_hourly
         WHERE plant_id = ? AND hour_at >= ? AND hour_at < ?
           AND data_status = 'COMPLETE' AND generation_kwh IS NOT NULL
        """
            + granularity.grouping;
    var buckets =
        jdbc.query(
            sql,
            (rs, n) ->
                new Bucket(
                    rs.getObject("latest", LocalDateTime.class),
                    rs.getLong("hours_known"),
                    rs.getBigDecimal("kwh")),
            plantId,
            start,
            end);
    var byPeriod = new HashMap<String, Bucket>();
    long known = 0;
    BigDecimal total = BigDecimal.ZERO;
    LocalDateTime latest = null;
    for (Bucket bucket : buckets) {
      if (bucket.hours() == 0) continue;
      known += bucket.hours();
      total = total.add(bucket.kwh());
      if (latest == null || latest.isBefore(bucket.latest())) latest = bucket.latest();
      byPeriod.put(granularity.period(bucket.latest()), bucket);
    }
    List<GenerationResponse.Item> items = new ArrayList<>();
    if (granularity != Granularity.TOTAL) {
      for (var cursor = start; cursor.isBefore(end); ) {
        var next = granularity.next(cursor);
        var period = granularity.period(cursor);
        var bucket = byPeriod.get(period);
        long expected = ChronoUnit.HOURS.between(cursor, next.isBefore(end) ? next : end);
        items.add(
            new GenerationResponse.Item(
                period,
                bucket == null ? null : bucket.kwh(),
                status(bucket == null ? 0 : bucket.hours(), expected)));
        cursor = next;
      }
    }
    return new GenerationResponse(
        plantId,
        from,
        to,
        granularity,
        "kWh",
        "SOURCE",
        status(known, ChronoUnit.HOURS.between(start, end)),
        latest == null ? null : latest.toLocalDate(),
        known == 0 ? null : total,
        items);
  }

  private static String status(long known, long expected) {
    if (known == 0) return "UNAVAILABLE";
    return known == expected ? "COMPLETE" : "PARTIAL";
  }
}
