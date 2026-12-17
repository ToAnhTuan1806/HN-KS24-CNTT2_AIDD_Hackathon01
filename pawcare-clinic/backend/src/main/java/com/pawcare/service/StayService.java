package com.pawcare.service;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.DailyReportResponse.CapacitySummary;
import com.pawcare.dto.DailyReportResponse.KennelCapacity;
import com.pawcare.dto.DailyReportResponse.RevenueSummary;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.entity.KennelType;
import com.pawcare.entity.RescheduleLog;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import com.pawcare.exception.ApiException;
import com.pawcare.repository.RescheduleLogRepository;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StayService {
  public static final int MAX_CAPACITY_PER_TYPE = 4;
  public static final int MAX_RESCHEDULES = 2;
  public static final int PAW10_MAX_DISCOUNT = 100_000;
  public static final String PAW10_CODE = "PAW10";
  public static final DateTimeFormatter STRICT_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private final StayRepository stayRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final LocalDate today;

  public StayService(
      StayRepository stayRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${pawcare.today:2026-12-20}") String configuredToday) {
    this.stayRepository = stayRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.today = parseStrictDate(configuredToday, "pawcare.today");
  }

  public List<Stay> listStays(String petName, String status) {
    String normalizedPetName = normalizeOptional(petName);
    StayStatus parsedStatus = parseOptionalStatus(status);
    return stayRepository.searchStays(normalizedPetName, parsedStatus);
  }

  @Transactional
  public Stay createStay(CreateStayRequest request) {
    if (request == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Request body is required");
    }
    String petName = requireNonBlank(request.petName(), "petName");
    String ownerName = requireNonBlank(request.ownerName(), "ownerName");
    KennelType kennelType = parseKennelType(request.kennelType());
    LocalDate checkInDate = parseStrictDate(request.checkInDate(), "checkInDate");
    if (checkInDate.isBefore(today)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "checkInDate cannot be before TODAY (" + today + ")");
    }
    Integer nights = request.nights();
    if (nights == null || nights < 1 || nights > 30) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "nights must be an integer between 1 and 30");
    }

    ensureCapacityAvailable(checkInDate, kennelType);

    Stay stay = new Stay();
    stay.setPetName(petName);
    stay.setOwnerName(ownerName);
    stay.setKennelType(kennelType);
    stay.setCheckInDate(checkInDate);
    stay.setNights(nights);
    stay.setTotalPrice(kennelType.getPricePerNight() * nights);
    stay.setStatus(StayStatus.BOOKED);
    stay.setRescheduleCount(0);
    stay.setTotalFee(0);
    stay.setDiscount(0);
    stay.setFinalAmount(0);
    return stayRepository.save(stay);
  }

  @Transactional
  public Stay cancelStay(Long stayId) {
    Stay stay = getStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled");
    }
    stay.setStatus(StayStatus.CANCELLED);
    return stayRepository.save(stay);
  }

  @Transactional
  public RescheduleResponse rescheduleStay(Long stayId, String rawNewDate) {
    LocalDate newDate = parseStrictDate(rawNewDate, "newDate");
    if (newDate.isBefore(today)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "newDate cannot be before TODAY (" + today + ")");
    }

    Stay stay = getStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be rescheduled");
    }
    if (newDate.equals(stay.getCheckInDate())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "newDate must be different from current checkInDate");
    }

    long daysBefore = ChronoUnit.DAYS.between(today, stay.getCheckInDate());
    if (daysBefore < 0) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Cannot reschedule a stay whose check-in date has already passed");
    }

    int currentCount = safeInt(stay.getRescheduleCount());
    if (currentCount >= MAX_RESCHEDULES) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Maximum reschedule limit (" + MAX_RESCHEDULES + ") reached");
    }

    ensureCapacityAvailable(newDate, stay.getKennelType());

    int fee = calculateRescheduleFee(stay.getTotalPrice(), daysBefore);
    LocalDate oldDate = stay.getCheckInDate();
    int currentTotalFee = safeInt(stay.getTotalFee());

    stay.setCheckInDate(newDate);
    stay.setRescheduleCount(currentCount + 1);
    stay.setTotalFee(currentTotalFee + fee);
    Stay savedStay = stayRepository.save(stay);

    RescheduleLog log = new RescheduleLog();
    log.setStayId(savedStay.getId());
    log.setOldDate(oldDate);
    log.setNewDate(newDate);
    log.setDaysBefore((int) daysBefore);
    log.setFee(fee);
    log.setRescheduledAt(today);
    rescheduleLogRepository.save(log);

    List<RescheduleLog> history = rescheduleLogRepository.findByStayIdOrderByIdAsc(savedStay.getId());
    return new RescheduleResponse(savedStay, fee, history);
  }

  public List<RescheduleLog> getRescheduleHistory(Long stayId) {
    getStayOrThrow(stayId);
    return rescheduleLogRepository.findByStayIdOrderByIdAsc(stayId);
  }

  @Transactional
  public Stay completeStay(Long stayId, String rawLoyaltyCode) {
    Stay stay = getStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be completed");
    }

    int discount = calculateLoyaltyDiscount(stay, rawLoyaltyCode);
    int totalFee = safeInt(stay.getTotalFee());
    int finalAmount = stay.getTotalPrice() + totalFee - discount;

    stay.setDiscount(discount);
    stay.setFinalAmount(finalAmount);
    stay.setStatus(StayStatus.COMPLETED);
    return stayRepository.save(stay);
  }

  public DailyReportResponse getDailyReport(String rawDate) {
    LocalDate date = parseStrictDate(rawDate, "date");

    long smallUsed =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            date, KennelType.SMALL, StayStatus.BOOKED);
    long largeUsed =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            date, KennelType.LARGE, StayStatus.BOOKED);

    CapacitySummary capacity =
        new CapacitySummary(
            new KennelCapacity(
                smallUsed, Math.max(0, MAX_CAPACITY_PER_TYPE - smallUsed), MAX_CAPACITY_PER_TYPE),
            new KennelCapacity(
                largeUsed, Math.max(0, MAX_CAPACITY_PER_TYPE - largeUsed), MAX_CAPACITY_PER_TYPE));

    List<Stay> completedStays = stayRepository.findByCheckInDateAndStatus(date, StayStatus.COMPLETED);
    int baseRevenue = 0;
    int rescheduleFeeRevenue = 0;
    int totalDiscount = 0;
    int netRevenue = 0;
    for (Stay stay : completedStays) {
      int price = safeInt(stay.getTotalPrice());
      int fee = safeInt(stay.getTotalFee());
      int discount = safeInt(stay.getDiscount());
      int finalAmount =
          (stay.getFinalAmount() == null || (stay.getFinalAmount() == 0 && price > 0 && discount == 0))
              ? price + fee - discount
              : stay.getFinalAmount();

      baseRevenue += price;
      rescheduleFeeRevenue += fee;
      totalDiscount += discount;
      netRevenue += finalAmount;
    }

    RevenueSummary revenue =
        new RevenueSummary(
            completedStays.size(), baseRevenue, rescheduleFeeRevenue, totalDiscount, netRevenue);
    return new DailyReportResponse(date, capacity, revenue);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || rawDate.trim().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is required (YYYY-MM-DD)");
    }
    try {
      return LocalDate.parse(rawDate.trim(), STRICT_DATE_FORMATTER);
    } catch (DateTimeParseException ex) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, fieldName + " must be a valid calendar date in YYYY-MM-DD format");
    }
  }

  private int calculateLoyaltyDiscount(Stay stay, String rawLoyaltyCode) {
    String code = normalizeOptional(rawLoyaltyCode);
    if (code == null) {
      return 0;
    }
    if (!PAW10_CODE.equals(code)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid loyaltyCode");
    }
    if (stay.getNights() < 2) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "loyaltyCode PAW10 requires a stay of at least 2 nights");
    }
    int rawDiscount = (int) Math.round(stay.getTotalPrice() * 0.10);
    return Math.min(rawDiscount, PAW10_MAX_DISCOUNT);
  }

  private int safeInt(Integer value) {
    return value == null ? 0 : value;
  }

  private Stay getStayOrThrow(Long stayId) {
    return stayRepository
        .findById(stayId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Stay not found"));
  }

  private void ensureCapacityAvailable(LocalDate date, KennelType kennelType) {
    long usedCapacity =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            date, kennelType, StayStatus.BOOKED);
    if (usedCapacity >= MAX_CAPACITY_PER_TYPE) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "Kennel " + kennelType + " is at full capacity (4/4) on " + date);
    }
  }

  private int calculateRescheduleFee(int totalPrice, long daysBefore) {
    if (daysBefore >= 3) {
      return 0;
    }
    if (daysBefore == 1 || daysBefore == 2) {
      return (int) Math.round(totalPrice * 0.15);
    }
    return (int) Math.round(totalPrice * 0.30);
  }

  private String requireNonBlank(String value, String fieldName) {
    if (value == null || value.trim().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must not be blank");
    }
    return value.trim();
  }

  private String normalizeOptional(String value) {
    if (value == null || value.trim().isEmpty()) {
      return null;
    }
    return value.trim();
  }

  private StayStatus parseOptionalStatus(String rawStatus) {
    String normalized = normalizeOptional(rawStatus);
    if (normalized == null) {
      return null;
    }
    try {
      return StayStatus.valueOf(normalized);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "Invalid status. Allowed values: BOOKED, CANCELLED, COMPLETED");
    }
  }

  private KennelType parseKennelType(String rawKennelType) {
    String normalized = requireNonBlank(rawKennelType, "kennelType");
    try {
      return KennelType.valueOf(normalized);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "kennelType must be SMALL or LARGE");
    }
  }
}
