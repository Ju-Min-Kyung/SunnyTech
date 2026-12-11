package com.sunnytech.batch.settlement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class SettlementCalculation {
  private static final int SCALE = 12;
  private static final BigDecimal ZERO = BigDecimal.ZERO;

  record Rate(BigDecimal generation, BigDecimal smp) {}

  record Change(LocalDateTime at, long sequence, long account, long quantity) {}

  record Allocation(
      long account,
      long unitSeconds,
      BigDecimal smp,
      BigDecimal rec,
      BigDecimal cost,
      long scheduled) {
    BigDecimal pnl() {
      return smp.add(rec).subtract(cost);
    }
  }

  record Result(
      BigDecimal generation,
      long smp,
      BigDecimal recQuantity,
      BigDecimal recPrice,
      long rec,
      long cost,
      long income,
      BigDecimal factor,
      long platformAmount,
      long remainder,
      Allocation platform,
      List<Allocation> users) {}

  private record Hour(
      long seconds, BigDecimal generation, BigDecimal smp, Map<Long, Long> unitSeconds) {}

  private static final class Totals {
    long unitSeconds;
    BigDecimal smp = ZERO;
    BigDecimal rec = ZERO;
    BigDecimal cost = ZERO;

    BigDecimal pnl() {
      return smp.add(rec).subtract(cost);
    }

    Allocation allocation(long account, BigDecimal pool, BigDecimal positive) {
      BigDecimal eligible = pnl().max(ZERO);
      BigDecimal payout =
          positive.compareTo(pool) > 0
              ? eligible.multiply(pool).divide(positive, 0, RoundingMode.DOWN)
              : eligible;
      return new Allocation(
          account,
          unitSeconds,
          smp,
          rec,
          cost,
          payout.setScale(0, RoundingMode.DOWN).longValueExact());
    }
  }

  Result calculate(
      LocalDateTime start,
      LocalDateTime end,
      long fullMonthSeconds,
      long platformAccount,
      long issuedUnits,
      long monthlyCost,
      BigDecimal recWeight,
      BigDecimal recPrice,
      Map<LocalDateTime, Rate> rates,
      List<Change> changes) {
    long duration = seconds(start, end);
    if (duration <= 0 || issuedUnits <= 0) {
      throw new IllegalArgumentException("Invalid settlement duration or issued units");
    }
    var holdings = new TreeMap<Long, Long>();
    holdings.put(platformAccount, issuedUnits);
    var ordered =
        changes.stream()
            .sorted(java.util.Comparator.comparing(Change::at).thenComparingLong(Change::sequence))
            .toList();
    var hours = new ArrayList<Hour>();
    BigDecimal generation = ZERO;
    BigDecimal rawSmp = ZERO;
    int next = 0;
    for (LocalDateTime at = start; at.isBefore(end); ) {
      LocalDateTime hour = at.truncatedTo(ChronoUnit.HOURS);
      LocalDateTime limit = hour.plusHours(1).isBefore(end) ? hour.plusHours(1) : end;
      while (next < ordered.size() && !ordered.get(next).at().isAfter(at)) {
        next = applyTrade(ordered, next, holdings, platformAccount);
      }
      Rate rate = rates.get(hour);
      if (rate == null) {
        throw new IllegalStateException("Missing required generation or SMP");
      }
      long hourSeconds = seconds(at, limit);
      BigDecimal kwh = divide(rate.generation.multiply(BigDecimal.valueOf(hourSeconds)), 3600);
      BigDecimal hourlySmp = kwh.multiply(rate.smp);
      BigDecimal hoursTotal =
          BigDecimal.valueOf(issuedUnits).multiply(BigDecimal.valueOf(hourSeconds));
      var weights = new TreeMap<Long, Long>();
      LocalDateTime interval = at;
      while (next < ordered.size() && ordered.get(next).at().isBefore(limit)) {
        LocalDateTime changeAt = ordered.get(next).at();
        addWeights(holdings, weights, seconds(interval, changeAt));
        next = applyTrade(ordered, next, holdings, platformAccount);
        interval = changeAt;
      }
      addWeights(holdings, weights, seconds(interval, limit));
      long totalWeight = weights.values().stream().reduce(0L, Math::addExact);
      if (hoursTotal.compareTo(BigDecimal.valueOf(totalWeight)) != 0) {
        throw new SettlementReconciliationException("Share-second reconciliation failed");
      }
      hours.add(new Hour(hourSeconds, kwh, hourlySmp, weights));
      generation = generation.add(kwh);
      rawSmp = rawSmp.add(hourlySmp);
      at = limit;
    }

    BigDecimal recQuantity = generation.movePointLeft(3).multiply(recWeight);
    long smp = money(rawSmp);
    long rec = money(recQuantity.multiply(recPrice));
    long cost =
        money(
            divide(
                BigDecimal.valueOf(monthlyCost).multiply(BigDecimal.valueOf(duration)),
                fullMonthSeconds));
    long income = Math.max(0, Math.subtractExact(Math.addExact(smp, rec), cost));
    var totals = new TreeMap<Long, Totals>();
    totals.put(platformAccount, new Totals());
    BigDecimal distributedSmp = ZERO;
    BigDecimal distributedRec = ZERO;
    BigDecimal distributedCost = ZERO;
    BigDecimal absoluteSmp =
        hours.stream().map(hour -> hour.smp.abs()).reduce(ZERO, BigDecimal::add);
    BigDecimal smpAdjustment = BigDecimal.valueOf(smp).subtract(rawSmp);
    int lastSmp = -1;
    int lastGeneration = -1;
    for (int i = 0; i < hours.size(); i++) {
      if (hours.get(i).smp.signum() != 0) {
        lastSmp = i;
      }
      if (hours.get(i).generation.signum() != 0) {
        lastGeneration = i;
      }
    }
    for (int index = 0; index < hours.size(); index++) {
      Hour hour = hours.get(index);
      boolean last = index == hours.size() - 1;
      BigDecimal hourlySmp =
          hour.smp.signum() == 0
              ? ZERO
              : index == lastSmp
                  ? BigDecimal.valueOf(smp).subtract(distributedSmp)
                  : hour.smp
                      .add(
                          smpAdjustment
                              .multiply(hour.smp.abs())
                              .divide(absoluteSmp, SCALE, RoundingMode.HALF_UP))
                      .setScale(SCALE, RoundingMode.HALF_UP);
      BigDecimal hourlyRec =
          hour.generation.signum() == 0
              ? ZERO
              : index == lastGeneration
                  ? BigDecimal.valueOf(rec).subtract(distributedRec)
                  : BigDecimal.valueOf(rec)
                      .multiply(hour.generation)
                      .divide(generation, SCALE, RoundingMode.DOWN);
      BigDecimal hourlyCost =
          last
              ? BigDecimal.valueOf(cost).subtract(distributedCost)
              : divide(
                  BigDecimal.valueOf(cost).multiply(BigDecimal.valueOf(hour.seconds)), duration);
      distributedSmp = distributedSmp.add(hourlySmp);
      distributedRec = distributedRec.add(hourlyRec);
      distributedCost = distributedCost.add(hourlyCost);
      allocate(hour, issuedUnits, totals, hourlySmp, hourlyRec, hourlyCost);
    }
    BigDecimal reconciled = totals.values().stream().map(Totals::pnl).reduce(ZERO, BigDecimal::add);
    if (reconciled.compareTo(
            BigDecimal.valueOf(smp).add(BigDecimal.valueOf(rec)).subtract(BigDecimal.valueOf(cost)))
        != 0) {
      throw new SettlementReconciliationException("P&L reconciliation failed");
    }
    BigDecimal positive =
        totals.values().stream().map(t -> t.pnl().max(ZERO)).reduce(ZERO, BigDecimal::add);
    BigDecimal pool = BigDecimal.valueOf(income);
    BigDecimal factor =
        income == 0 || positive.signum() == 0
            ? ZERO
            : positive.compareTo(pool) <= 0
                ? BigDecimal.ONE
                : pool.divide(positive, 24, RoundingMode.DOWN);
    Allocation platform =
        totals.remove(platformAccount).allocation(platformAccount, pool, positive);
    var users =
        totals.entrySet().stream()
            .filter(e -> e.getValue().unitSeconds > 0)
            .map(e -> e.getValue().allocation(e.getKey(), pool, positive))
            .toList();
    long scheduled = users.stream().map(Allocation::scheduled).reduce(0L, Math::addExact);
    long remainder = Math.subtractExact(income, Math.addExact(platform.scheduled, scheduled));
    if (remainder < 0) {
      throw new SettlementReconciliationException("Distribution reconciliation failed");
    }
    return new Result(
        generation,
        smp,
        recQuantity,
        recPrice,
        rec,
        cost,
        income,
        factor,
        platform.scheduled,
        remainder,
        platform,
        users);
  }

  private static void allocate(
      Hour hour,
      long issued,
      Map<Long, Totals> totals,
      BigDecimal smp,
      BigDecimal rec,
      BigDecimal cost) {
    BigDecimal denominator = BigDecimal.valueOf(Math.multiplyExact(issued, hour.seconds));
    BigDecimal smpLeft = smp;
    BigDecimal recLeft = rec;
    BigDecimal costLeft = cost;
    long weightLeft = denominator.longValueExact();
    for (var entry : hour.unitSeconds.entrySet()) {
      long weight = entry.getValue();
      boolean last = weightLeft == weight;
      BigDecimal share = BigDecimal.valueOf(weight);
      BigDecimal smpShare = last ? smpLeft : proportion(smp, share, denominator);
      BigDecimal recShare = last ? recLeft : proportion(rec, share, denominator);
      BigDecimal costShare = last ? costLeft : proportion(cost, share, denominator);
      var account = totals.computeIfAbsent(entry.getKey(), ignored -> new Totals());
      account.unitSeconds = Math.addExact(account.unitSeconds, weight);
      account.smp = account.smp.add(smpShare);
      account.rec = account.rec.add(recShare);
      account.cost = account.cost.add(costShare);
      smpLeft = smpLeft.subtract(smpShare);
      recLeft = recLeft.subtract(recShare);
      costLeft = costLeft.subtract(costShare);
      weightLeft -= weight;
    }
  }

  private static int applyTrade(
      List<Change> changes, int next, Map<Long, Long> holdings, long platformAccount) {
    Change first = changes.get(next);
    long net = 0;
    int legs = 0;
    boolean hasPlatform = false;
    while (next < changes.size() && changes.get(next).sequence == first.sequence) {
      Change change = changes.get(next++);
      if (!change.at.equals(first.at)) {
        throw new SettlementReconciliationException("Trade time mismatch");
      }
      long quantity = Math.addExact(holdings.getOrDefault(change.account, 0L), change.quantity);
      if (quantity < 0) {
        throw new SettlementReconciliationException("Negative historical holding");
      }
      if (quantity == 0) {
        holdings.remove(change.account);
      } else {
        holdings.put(change.account, quantity);
      }
      net = Math.addExact(net, change.quantity);
      legs++;
      hasPlatform |= change.account == platformAccount;
    }
    if (net != 0 || legs != 2 || !hasPlatform) {
      throw new SettlementReconciliationException("Trade share ledger did not balance");
    }
    return next;
  }

  private static void addWeights(Map<Long, Long> holdings, Map<Long, Long> weights, long seconds) {
    if (seconds == 0) {
      return;
    }
    holdings.forEach(
        (account, quantity) ->
            weights.merge(account, Math.multiplyExact(quantity, seconds), Math::addExact));
  }

  private static BigDecimal proportion(BigDecimal value, BigDecimal weight, BigDecimal total) {
    return value.multiply(weight).divide(total, SCALE, RoundingMode.DOWN);
  }

  private static long seconds(LocalDateTime start, LocalDateTime end) {
    return ChronoUnit.SECONDS.between(start, end);
  }

  private static BigDecimal divide(BigDecimal value, long divisor) {
    return value.divide(BigDecimal.valueOf(divisor), SCALE, RoundingMode.HALF_UP);
  }

  private static long money(BigDecimal value) {
    return value.setScale(0, RoundingMode.HALF_UP).longValueExact();
  }
}
