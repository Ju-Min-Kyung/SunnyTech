package com.sunnytech.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:revenue;MODE=MySQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RevenueApiTest {
  private static final LocalDateTime START = LocalDateTime.parse("2026-08-31T22:00");
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;

  @BeforeEach
  void prepareInputs() {
    db.execute(
        """
        CREATE TABLE IF NOT EXISTS plant (
          id BIGINT PRIMARY KEY, market_region VARCHAR(32), rec_weight DECIMAL(12,6),
          monthly_cost_krw BIGINT, issued_at DATETIME(6))
        """);
    db.execute(
        """
        CREATE TABLE IF NOT EXISTS generation_hourly (
          plant_id BIGINT, hour_at DATETIME, generation_kwh DECIMAL(24,9), data_status VARCHAR(32),
          PRIMARY KEY (plant_id, hour_at))
        """);
    db.execute(
        """
        CREATE TABLE IF NOT EXISTS smp_hourly (
          market_region VARCHAR(32), hour_at DATETIME, price_krw_per_kwh DECIMAL(24,9),
          data_status VARCHAR(32), PRIMARY KEY (market_region, hour_at))
        """);
    db.execute(
        """
        CREATE TABLE IF NOT EXISTS rec_daily (
          market_region VARCHAR(32), trade_date DATE, average_price_krw DECIMAL(24,9),
          trade_volume BIGINT, data_status VARCHAR(32), PRIMARY KEY (market_region, trade_date))
        """);
    db.update(
        "INSERT INTO plant VALUES (1, 'LAND', 1.25, 930, ?)",
        LocalDateTime.parse("2026-08-31T12:15"));
    db.update(
        """
        INSERT INTO rec_daily VALUES
          ('LAND','2026-08-01',1000,1,'COMPLETE'),
          ('LAND','2026-08-20',2000,3,'COMPLETE'),
          ('LAND','2026-09-01',6000,10,'COMPLETE'),
          ('JEJU','2026-08-20',5000,100,'COMPLETE')
        """);
  }

  @Test
  void returnsMonthlyRevenueFromMatchedHourlyPricesAndVolumeWeightedRec() throws Exception {
    generation(START.minusHours(1), 5000);
    generation(START, 100);
    generation(START.plusHours(1), 300);
    generation(START.plusHours(2), 6000);
    price("LAND", START, 50);
    price("LAND", START.plusHours(1), 150);
    price("JEJU", START, 800);

    mvc.perform(months(1, "2026-08", "2026-09"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.plantId").value(1))
        .andExpect(jsonPath("$.dataType").value("ESTIMATED"))
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].month").value("2026-08"))
        .andExpect(jsonPath("$.items[0].generationKwh").value(400))
        .andExpect(jsonPath("$.items[0].smpWeightedAverageKrwPerKwh").value(125))
        .andExpect(jsonPath("$.items[0].smpRevenueKrw").value(50000))
        .andExpect(jsonPath("$.items[0].recQuantity").value(0.5))
        .andExpect(jsonPath("$.items[0].recPriceKrwPerRec").value(1750))
        .andExpect(jsonPath("$.items[0].recRevenueKrw").value(875))
        .andExpect(jsonPath("$.items[0].totalRevenueKrw").value(50875))
        .andExpect(jsonPath("$.items[0].operatingCostKrw").value(3))
        .andExpect(jsonPath("$.items[0].operatingPnlKrw").value(50872))
        .andExpect(jsonPath("$.items[0].distributableIncomeKrw").value(50872))
        .andExpect(jsonPath("$.items[0].dataStatus").value("COMPLETE"))
        .andExpect(jsonPath("$.items[0].settlementEligible").value(true));
  }

  @Test
  void usesKoreanMonthAndNextHourForUtcIssuance() throws Exception {
    var septemberStart = LocalDateTime.parse("2026-09-01T00:00");
    db.update(
        "UPDATE plant SET issued_at = ?, monthly_cost_krw = 720 WHERE id=1",
        LocalDateTime.parse("2026-08-31T15:30"));
    for (int hour = 0; hour < 720; hour++) {
      generation(septemberStart.plusHours(hour), hour == 0 ? 5000 : 1);
      price("LAND", septemberStart.plusHours(hour), 100);
    }

    mvc.perform(months(1, "2026-08", "2026-10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].settlementEligible").value(false))
        .andExpect(jsonPath("$.items[0].operatingCostKrw").value(720))
        .andExpect(jsonPath("$.items[1].generationKwh").value(719))
        .andExpect(jsonPath("$.items[1].smpRevenueKrw").value(71900))
        .andExpect(jsonPath("$.items[1].operatingCostKrw").value(719))
        .andExpect(jsonPath("$.items[1].settlementEligible").value(true));
  }

  @Test
  void skipsIssuanceMonthWhenFirstEligibleHourFallsInNextMonth() throws Exception {
    var septemberStart = LocalDateTime.parse("2026-09-01T00:00");
    db.update(
        "UPDATE plant SET issued_at = ?, monthly_cost_krw = 720 WHERE id=1",
        LocalDateTime.parse("2026-08-31T14:30"));
    generation(septemberStart.minusHours(1), 5000);
    price("LAND", septemberStart.minusHours(1), 100);
    for (int hour = 0; hour < 720; hour++) {
      generation(septemberStart.plusHours(hour), 1);
      price("LAND", septemberStart.plusHours(hour), 100);
    }

    mvc.perform(months(1, "2026-08", "2026-10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].generationKwh").value(nullValue()))
        .andExpect(jsonPath("$.items[0].operatingCostKrw").value(0))
        .andExpect(jsonPath("$.items[0].settlementEligible").value(false))
        .andExpect(jsonPath("$.items[1].generationKwh").value(720))
        .andExpect(jsonPath("$.items[1].smpRevenueKrw").value(72000))
        .andExpect(jsonPath("$.items[1].operatingCostKrw").value(720))
        .andExpect(jsonPath("$.items[1].settlementEligible").value(true));
  }

  @Test
  void measuredZeroKeepsOperatingLossAndClampsDistribution() throws Exception {
    db.update("UPDATE plant SET issued_at = ? WHERE id=1", LocalDateTime.parse("2026-08-31T13:00"));
    for (int i = 0; i < 2; i++) {
      generation(START.plusHours(i), 0);
      price("LAND", START.plusHours(i), 100);
    }
    mvc.perform(months(1, "2026-08", "2026-09"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].dataStatus").value("COMPLETE"))
        .andExpect(jsonPath("$.items[0].smpRevenueKrw").value(0))
        .andExpect(jsonPath("$.items[0].recRevenueKrw").value(0))
        .andExpect(jsonPath("$.items[0].operatingPnlKrw").value(-3))
        .andExpect(jsonPath("$.items[0].distributableIncomeKrw").value(0));
  }

  @Test
  void missingPriceLeavesIndependentFieldsAvailable() throws Exception {
    generation(START, 100);
    generation(START.plusHours(1), 300);
    price("LAND", START, 50);
    price("JEJU", START.plusHours(1), 150);
    mvc.perform(months(1, "2026-08", "2026-09"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].generationKwh").value(400))
        .andExpect(jsonPath("$.items[0].recRevenueKrw").value(875))
        .andExpect(jsonPath("$.items[0].smpRevenueKrw").value(nullValue()))
        .andExpect(jsonPath("$.items[0].totalRevenueKrw").value(nullValue()))
        .andExpect(jsonPath("$.items[0].distributableIncomeKrw").value(nullValue()))
        .andExpect(jsonPath("$.items[0].settlementEligible").value(false));
  }

  @ParameterizedTest
  @CsvSource({"2026-08,2026-08", "2026-09,2026-08", "2026-13,2027-01", "2026-8,2026-09"})
  void rejectsInvalidPeriods(String from, String to) throws Exception {
    mvc.perform(months(1, from, to))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
  }

  @Test
  void requiresEndMonth() throws Exception {
    mvc.perform(get("/api/v1/plants/1/revenue").param("fromMonth", "2026-08"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
  }

  @Test
  void unknownPlantReturnsNotFound() throws Exception {
    mvc.perform(months(9, "2026-08", "2026-09"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PLANT_NOT_FOUND"))
        .andExpect(jsonPath("$.message").doesNotHaveJsonPath());
  }

  private void generation(LocalDateTime hour, int kwh) {
    db.update("INSERT INTO generation_hourly VALUES (1, ?, ?, 'COMPLETE')", hour, kwh);
  }

  private void price(String region, LocalDateTime hour, int value) {
    db.update("INSERT INTO smp_hourly VALUES (?, ?, ?, 'COMPLETE')", region, hour, value);
  }

  private MockHttpServletRequestBuilder months(long plantId, String from, String to) {
    return get("/api/v1/plants/{plantId}/revenue", plantId)
        .param("fromMonth", from)
        .param("toMonth", to);
  }
}
