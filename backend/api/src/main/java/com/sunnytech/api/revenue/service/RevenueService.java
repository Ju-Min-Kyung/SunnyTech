package com.sunnytech.api.revenue.service;

import com.sunnytech.api.global.exception.BusinessException;
import com.sunnytech.api.global.exception.ErrorCode;
import com.sunnytech.api.revenue.dto.RevenueResponse;
import com.sunnytech.api.revenue.repository.RevenueRepository;
import com.sunnytech.api.revenue.repository.RevenueRepository.Energy;
import com.sunnytech.api.revenue.repository.RevenueRepository.Plant;
import com.sunnytech.api.revenue.repository.RevenueRepository.Rec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RevenueService {
  private static final ZoneId KST = ZoneId.of("Asia/Seoul");
  private static final Energy NO_ENERGY = new Energy(0, 0, null, null);
  private final RevenueRepository repository;

  RevenueService(RevenueRepository repository) {
    this.repository = repository;
  }

  @Transactional(readOnly = true)
  public RevenueResponse read(long plantId, YearMonth from, YearMonth to) {
    if (plantId <= 0 || from.getYear() < 1000 || to.getYear() > 9999 || !from.isBefore(to)) {
      throw new BusinessException(ErrorCode.INVALID_PERIOD);
    }
    Plant plant =
        repository
            .findPlant(plantId)
            .orElseThrow(() -> new BusinessException(ErrorCode.PLANT_NOT_FOUND));
    LocalDateTime start = from.atDay(1).atStartOfDay();
    LocalDateTime end = to.atDay(1).atStartOfDay();
    // The database stores issuance in UTC, while generation hours and months are in KST.
    LocalDateTime issuedInKst =
        plant.issued() == null
            ? null
            : plant.issued().atOffset(ZoneOffset.UTC).atZoneSameInstant(KST).toLocalDateTime();
    YearMonth issuanceMonth = issuedInKst == null ? null : YearMonth.from(issuedInKst);
    // Months before issuance remain available for historical reference.
    LocalDateTime issueMonthStart =
        issuanceMonth == null ? start : issuanceMonth.atDay(1).atStartOfDay();
    LocalDateTime eligibleFrom =
        issuedInKst == null ? start : issuedInKst.truncatedTo(ChronoUnit.HOURS);
    if (issuedInKst != null && eligibleFrom.isBefore(issuedInKst))
      eligibleFrom = eligibleFrom.plusHours(1);
    var energy =
        repository.monthlyEnergy(
            plantId, plant.region(), start, end, issueMonthStart, eligibleFrom);
    var prices = repository.monthlyRec(plant.region(), start, end);
    var items = new ArrayList<RevenueResponse.Item>();
    for (var month = from; month.isBefore(to); month = month.plusMonths(1)) {
      boolean issueMonth = month.equals(issuanceMonth);
      long fullHours = month.lengthOfMonth() * 24L;
      long hours =
          issueMonth
              ? ChronoUnit.HOURS.between(eligibleFrom, month.plusMonths(1).atDay(1).atStartOfDay())
              : fullHours;
      boolean issued = issuanceMonth != null && !month.isBefore(issuanceMonth) && hours > 0;
      items.add(
          item(
              month,
              plant,
              hours,
              fullHours,
              issued,
              energy.getOrDefault(month, NO_ENERGY),
              prices.get(month)));
    }
    return new RevenueResponse(plantId, "ESTIMATED", items);
  }

  private RevenueResponse.Item item(
      YearMonth month,
      Plant plant,
      long hours,
      long fullHours,
      boolean issued,
      Energy energy,
      Rec rec) {
    boolean full = hours > 0 && energy.hours() == hours;
    BigDecimal kwh = full ? energy.kwh() : null;
    BigDecimal rawSmp = full && energy.pricedHours() == hours ? energy.smp() : null;
    BigDecimal weightedSmp =
        rawSmp != null && kwh.signum() > 0 ? rawSmp.divide(kwh, 9, RoundingMode.HALF_UP) : null;
    BigDecimal smp = rawSmp == null ? null : rawSmp.setScale(0, RoundingMode.HALF_UP);
    BigDecimal quantity =
        kwh != null && plant.weight() != null
            ? kwh.movePointLeft(3).multiply(plant.weight())
            : null;
    BigDecimal recPrice = recPrice(rec);
    // Multiply before dividing so rounding the displayed price cannot alter revenue.
    BigDecimal recRevenue =
        quantity != null && recPrice != null
            ? quantity.multiply(rec.turnover()).divide(rec.volume(), 0, RoundingMode.HALF_UP)
            : null;
    BigDecimal total = smp != null && recRevenue != null ? smp.add(recRevenue) : null;
    BigDecimal cost =
        plant.cost() == null
            ? null
            : plant
                .cost()
                .multiply(BigDecimal.valueOf(hours))
                .divide(BigDecimal.valueOf(fullHours), 0, RoundingMode.HALF_UP);
    BigDecimal pnl = total != null && cost != null ? total.subtract(cost) : null;
    String status =
        pnl != null
            ? "COMPLETE"
            : (energy.hours() > 0 || recPrice != null ? "PARTIAL" : "UNAVAILABLE");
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

  private BigDecimal recPrice(Rec rec) {
    return rec != null
            && rec.invalidDays() == 0
            && rec.volume() != null
            && rec.volume().signum() > 0
        ? rec.turnover().divide(rec.volume(), 9, RoundingMode.HALF_UP)
        : null;
  }
}
