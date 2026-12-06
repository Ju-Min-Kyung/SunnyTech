package com.sunnytech.api.revenue;

import com.sunnytech.api.global.exception.CustomException;
import com.sunnytech.api.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RevenueQuery {
  private final JdbcTemplate jdbc;

  RevenueQuery(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private record Plant(String region, BigDecimal weight, BigDecimal cost, LocalDateTime issued) {}

  private record Energy(long hours, long pricedHours, BigDecimal kwh, BigDecimal smp) {
    static final Energy EMPTY = new Energy(0, 0, null, null);
  }

  private record Rec(BigDecimal turnover, BigDecimal volume, int invalidDays) {
    BigDecimal price() {
      return invalidDays == 0 && volume != null && volume.signum() > 0
          ? turnover.divide(volume, 9, RoundingMode.HALF_UP)
          : null;
    }
  }

  @Transactional(readOnly = true)
  public RevenueResponse read(long plantId, YearMonth from, YearMonth to) {
    Plant plant =
        jdbc
            .query(
                """
SELECT market_region, rec_weight, monthly_cost_krw, issued_at FROM plant WHERE id = ?
""",
                (rs, i) ->
                    new Plant(
                        rs.getString(1),
                        rs.getBigDecimal(2),
                        rs.getBigDecimal(3),
                        rs.getObject(4, LocalDateTime.class)),
                plantId)
            .stream()
            .findFirst()
            .orElseThrow(() -> new CustomException(ErrorCode.PLANT_NOT_FOUND));
    LocalDateTime start = from.atDay(1).atStartOfDay();
    LocalDateTime end = to.atDay(1).atStartOfDay();
    // Months before issuance remain available for historical reference.
    LocalDateTime issueMonthStart =
        plant.issued == null ? start : YearMonth.from(plant.issued).atDay(1).atStartOfDay();
    LocalDateTime eligibleFrom =
        plant.issued == null ? start : plant.issued.truncatedTo(ChronoUnit.HOURS);
    if (plant.issued != null && eligibleFrom.isBefore(plant.issued))
      eligibleFrom = eligibleFrom.plusHours(1);
    var energy = energy(plantId, plant.region, start, end, issueMonthStart, eligibleFrom);
    var prices = rec(plant.region, start, end);
    var items = new ArrayList<RevenueResponse.Item>();
    for (var month = from; month.isBefore(to); month = month.plusMonths(1)) {
      boolean issueMonth = plant.issued != null && month.equals(YearMonth.from(plant.issued));
      long fullHours = month.lengthOfMonth() * 24L;
      long hours =
          issueMonth
              ? ChronoUnit.HOURS.between(eligibleFrom, month.plusMonths(1).atDay(1).atStartOfDay())
              : fullHours;
      boolean issued =
          plant.issued != null && !month.isBefore(YearMonth.from(plant.issued)) && hours > 0;
      items.add(
          item(
              month,
              plant,
              hours,
              fullHours,
              issued,
              energy.getOrDefault(month, Energy.EMPTY),
              prices.get(month)));
    }
    return new RevenueResponse(plantId, "ESTIMATED", items);
  }

  private Map<YearMonth, Energy> energy(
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

  private Map<YearMonth, Rec> rec(String region, LocalDateTime start, LocalDateTime end) {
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

  private RevenueResponse.Item item(
      YearMonth month,
      Plant plant,
      long hours,
      long fullHours,
      boolean issued,
      Energy energy,
      Rec rec) {
    boolean full = hours > 0 && energy.hours == hours;
    BigDecimal kwh = full ? energy.kwh : null;
    BigDecimal rawSmp = full && energy.pricedHours == hours ? energy.smp : null;
    BigDecimal weightedSmp =
        rawSmp != null && kwh.signum() > 0 ? rawSmp.divide(kwh, 9, RoundingMode.HALF_UP) : null;
    BigDecimal smp = rawSmp == null ? null : rawSmp.setScale(0, RoundingMode.HALF_UP);
    BigDecimal quantity =
        kwh != null && plant.weight != null ? kwh.movePointLeft(3).multiply(plant.weight) : null;
    BigDecimal recPrice = rec == null ? null : rec.price();
    // Multiply before dividing so rounding the displayed price cannot alter revenue.
    BigDecimal recRevenue =
        quantity != null && recPrice != null
            ? quantity.multiply(rec.turnover).divide(rec.volume, 0, RoundingMode.HALF_UP)
            : null;
    BigDecimal total = smp != null && recRevenue != null ? smp.add(recRevenue) : null;
    BigDecimal cost =
        plant.cost == null
            ? null
            : plant
                .cost
                .multiply(BigDecimal.valueOf(hours))
                .divide(BigDecimal.valueOf(fullHours), 0, RoundingMode.HALF_UP);
    BigDecimal pnl = total != null && cost != null ? total.subtract(cost) : null;
    String status =
        pnl != null
            ? "COMPLETE"
            : (energy.hours > 0 || recPrice != null ? "PARTIAL" : "UNAVAILABLE");
    return new RevenueResponse.Item(
        month,
        kwh,
        weightedSmp,
        smp,
        quantity,
        recPrice,
        recRevenue,
        total,
        cost,
        pnl,
        pnl == null ? null : pnl.max(BigDecimal.ZERO),
        status,
        issued && pnl != null);
  }
}
