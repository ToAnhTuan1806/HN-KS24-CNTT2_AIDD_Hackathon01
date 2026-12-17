package com.pawcare.dto;

import java.time.LocalDate;

public record DailyReportResponse(
    LocalDate date,
    CapacitySummary capacity,
    RevenueSummary revenue) {

  public record KennelCapacity(long used, long available, int max) {}

  public record CapacitySummary(KennelCapacity small, KennelCapacity large) {}

  public record RevenueSummary(
      int completedCount,
      int baseRevenue,
      int rescheduleFeeRevenue,
      int totalDiscount,
      int netRevenue) {}
}
