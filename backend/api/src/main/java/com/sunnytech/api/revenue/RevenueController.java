package com.sunnytech.api.revenue;

import com.sunnytech.api.global.exception.CustomException;
import com.sunnytech.api.global.exception.ErrorCode;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import org.springframework.web.bind.annotation.*;

@RestController
class RevenueController {
  private final RevenueQuery query;

  RevenueController(RevenueQuery query) {
    this.query = query;
  }

  @GetMapping("/api/v1/plants/{plantId}/revenue")
  RevenueResponse revenue(
      @PathVariable("plantId") long plantId,
      @RequestParam("fromMonth") String fromMonth,
      @RequestParam("toMonth") String toMonth) {
    YearMonth from = parseMonth(fromMonth);
    YearMonth to = parseMonth(toMonth);
    if (plantId <= 0 || from.getYear() < 1000 || to.getYear() > 9999 || !from.isBefore(to)) {
      throw new CustomException(ErrorCode.INVALID_PERIOD);
    }
    return query.read(plantId, from, to);
  }

  private YearMonth parseMonth(String value) {
    try {
      return YearMonth.parse(value);
    } catch (DateTimeParseException e) {
      throw new CustomException(ErrorCode.INVALID_PERIOD);
    }
  }
}
