package com.sunnytech.api.plant.service;

import com.sunnytech.api.global.exception.BusinessException;
import com.sunnytech.api.global.exception.ErrorCode;
import com.sunnytech.api.plant.dto.PlantDetailResponse;
import com.sunnytech.api.plant.repository.PlantDetailRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlantDetailService {
  private static final ZoneId KST = ZoneId.of("Asia/Seoul");
  private final PlantDetailRepository repository;
  private final Clock clock;

  @Autowired
  public PlantDetailService(PlantDetailRepository repository) {
    this(repository, Clock.systemUTC());
  }

  PlantDetailService(PlantDetailRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PlantDetailResponse read(long plantId) {
    if (plantId <= 0) throw new BusinessException(ErrorCode.INVALID_PLANT_ID);
    var plant =
        repository
            .find(plantId)
            .orElseThrow(() -> new BusinessException(ErrorCode.PLANT_NOT_FOUND));
    var now = clock.instant();
    var today = now.atZone(KST).toLocalDate();
    String status =
        plant.issuedAt() == null || plant.tradingStatus() == null ? "DRAFT" : plant.tradingStatus();
    boolean valid =
        plant.unitPriceKrw() != null
            && plant.unitPriceKrw() > 0
            && plant.effectiveAt() != null
            && !now.isBefore(plant.effectiveAt().toInstant(ZoneOffset.UTC))
            && (plant.validUntilAt() == null
                || now.isBefore(plant.validUntilAt().toInstant(ZoneOffset.UTC)));
    boolean ended =
        "ENDED".equals(plant.operationStatus())
            || "CLOSED".equals(plant.operationStatus())
            || (plant.operationEndDate() != null && !today.isBefore(plant.operationEndDate()));
    BigDecimal yield =
        plant.annualDividendPerUnitKrw() != null
                && plant.unitPriceKrw() != null
                && plant.unitPriceKrw() > 0
            ? BigDecimal.valueOf(plant.annualDividendPerUnitKrw())
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(plant.unitPriceKrw()), 8, RoundingMode.HALF_UP)
            : null;
    return new PlantDetailResponse(
        plant.plantId(),
        plant.name(),
        plant.description(),
        plant.region(),
        plant.capacityKw(),
        plant.operationStartDate(),
        plant.operationEndDate(),
        plant.recWeight(),
        plant.monthlyOperatingCostKrw(),
        plant.unitPriceKrw(),
        plant.priceVersion(),
        plant.totalUnits(),
        plant.availableUnits(),
        yield,
        status,
        valid && "ACTIVE".equals(status) && !ended,
        valid && ("ACTIVE".equals(status) || "SUSPENDED".equals(status)),
        kst(plant.effectiveAt()),
        kst(plant.validUntilAt()),
        plant.operationStatus(),
        plant.dataAsOf() == null ? null : kst(plant.dataAsOf()).toLocalDate(),
        "ESTIMATED");
  }

  private static OffsetDateTime kst(LocalDateTime utc) {
    return utc == null
        ? null
        : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(KST).toOffsetDateTime();
  }
}
