package com.sunnytech.api.generation.repository;

import com.sunnytech.api.generation.GenerationGranularity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GenerationRepository {
  private final JdbcTemplate jdbc;

  GenerationRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Bucket(LocalDateTime latest, long hours, BigDecimal kwh) {}

  public boolean plantExists(long plantId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM plant WHERE id = ?)", Boolean.class, plantId));
  }

  public List<Bucket> findBuckets(
      long plantId, LocalDateTime start, LocalDateTime end, GenerationGranularity granularity) {
    String grouping =
        switch (granularity) {
          case TOTAL -> "";
          case HOURLY -> " GROUP BY hour_at";
          case DAILY -> " GROUP BY CAST(hour_at AS DATE)";
          case MONTHLY -> " GROUP BY YEAR(hour_at), MONTH(hour_at)";
        };
    // The importer stores KST interval starts in MySQL DATETIME.
    var sql =
        """
        SELECT MAX(hour_at) AS latest, COUNT(*) AS hours_known, SUM(generation_kwh) AS kwh
          FROM generation_hourly
         WHERE plant_id = ? AND hour_at >= ? AND hour_at < ?
           AND data_status = 'COMPLETE' AND generation_kwh IS NOT NULL
        """
            + grouping;
    return jdbc.query(
        sql,
        (rs, n) ->
            new Bucket(
                rs.getObject("latest", LocalDateTime.class),
                rs.getLong("hours_known"),
                rs.getBigDecimal("kwh")),
        plantId,
        start,
        end);
  }
}
