package com.sunnytech.api.revenue.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RevenueRepository {
  private final JdbcTemplate jdbc;

  RevenueRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Plant(String region, BigDecimal weight, BigDecimal cost, LocalDateTime issued) {}

  public record Energy(long hours, long pricedHours, BigDecimal kwh, BigDecimal smp) {}

  public record Rec(BigDecimal turnover, BigDecimal volume, int invalidDays) {}

  public Optional<Plant> findPlant(long plantId) {
    return jdbc
        .query(
            "SELECT market_region, rec_weight, monthly_cost_krw, issued_at FROM plant WHERE id = ?",
            (rs, i) ->
                new Plant(
                    rs.getString(1),
                    rs.getBigDecimal(2),
                    rs.getBigDecimal(3),
                    rs.getObject(4, LocalDateTime.class)),
            plantId)
        .stream()
        .findFirst();
  }

  public Map<YearMonth, Energy> monthlyEnergy(
      long plantId,
      String region,
      LocalDateTime start,
      LocalDateTime end,
      LocalDateTime issueMonthStart,
      LocalDateTime eligibleFrom) {
    var result = new HashMap<YearMonth, Energy>();
    jdbc.query(
        """
        SELECT YEAR(g.hour_at), MONTH(g.hour_at), COUNT(g.generation_kwh),
               COUNT(s.price_krw_per_kwh), SUM(g.generation_kwh),
               SUM(g.generation_kwh * s.price_krw_per_kwh)
          FROM generation_hourly g
          LEFT JOIN smp_hourly s ON s.market_region = ? AND s.hour_at = g.hour_at
                               AND s.data_status = 'COMPLETE'
         WHERE g.plant_id = ? AND g.hour_at >= ? AND g.hour_at < ?
           AND (g.hour_at < ? OR g.hour_at >= ?)
           AND g.data_status = 'COMPLETE' AND g.generation_kwh IS NOT NULL
         GROUP BY YEAR(g.hour_at), MONTH(g.hour_at)
        """,
        rs -> {
          result.put(
              YearMonth.of(rs.getInt(1), rs.getInt(2)),
              new Energy(rs.getLong(3), rs.getLong(4), rs.getBigDecimal(5), rs.getBigDecimal(6)));
        },
        region,
        plantId,
        start,
        end,
        issueMonthStart,
        eligibleFrom);
    return result;
  }

  public Map<YearMonth, Rec> monthlyRec(String region, LocalDateTime start, LocalDateTime end) {
    var result = new HashMap<YearMonth, Rec>();
    jdbc.query(
        """
        SELECT YEAR(trade_date), MONTH(trade_date),
               SUM(average_price_krw * trade_volume), SUM(trade_volume),
               SUM(CASE WHEN data_status = 'COMPLETE' AND
                      (trade_volume = 0 OR (trade_volume > 0 AND average_price_krw IS NOT NULL))
                      THEN 0 ELSE 1 END)
          FROM rec_daily WHERE market_region = ? AND trade_date >= ? AND trade_date < ?
         GROUP BY YEAR(trade_date), MONTH(trade_date)
        """,
        rs -> {
          result.put(
              YearMonth.of(rs.getInt(1), rs.getInt(2)),
              new Rec(rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5)));
        },
        region,
        start.toLocalDate(),
        end.toLocalDate());
    return result;
  }
}
