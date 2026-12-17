package com.pawcare.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.entity.KennelType;
import com.pawcare.entity.RescheduleLog;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import com.pawcare.exception.ApiException;
import com.pawcare.repository.RescheduleLogRepository;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class StayServiceTest {
  @Mock private StayRepository stayRepository;
  @Mock private RescheduleLogRepository rescheduleLogRepository;

  private StayService stayService;

  @BeforeEach
  void setUp() {
    stayService = new StayService(stayRepository, rescheduleLogRepository, "2026-12-20");
  }

  @Test
  void listStaysTrimsPetNameAndRejectsInvalidStatus() {
    when(stayRepository.searchStays("milo", StayStatus.BOOKED)).thenReturn(List.of());
    stayService.listStays(" milo ", "BOOKED");
    verify(stayRepository).searchStays("milo", StayStatus.BOOKED);

    ApiException ex =
        assertThrows(ApiException.class, () -> stayService.listStays(null, "INVALID"));
    assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
  }

  @Test
  void createStayCalculatesTotalPriceAndSavesBooked() {
    CreateStayRequest req =
        new CreateStayRequest("  Corgi  ", "  Nguyen An  ", "LARGE", "2026-12-26", 3);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    Stay created = stayService.createStay(req);
    assertEquals("Corgi", created.getPetName());
    assertEquals("Nguyen An", created.getOwnerName());
    assertEquals(750_000, created.getTotalPrice());
    assertEquals(StayStatus.BOOKED, created.getStatus());
  }

  @Test
  void createStayRejectsInvalidCalendarDatePastDateAndBadNights() {
    ApiException badDate =
        assertThrows(
            ApiException.class,
            () ->
                stayService.createStay(
                    new CreateStayRequest("Lu", "Owner", "SMALL", "2026-02-31", 2)));
    assertEquals(HttpStatus.BAD_REQUEST, badDate.getStatus());

    ApiException pastDate =
        assertThrows(
            ApiException.class,
            () ->
                stayService.createStay(
                    new CreateStayRequest("Lu", "Owner", "SMALL", "2026-12-19", 2)));
    assertEquals(HttpStatus.BAD_REQUEST, pastDate.getStatus());

    ApiException badNights =
        assertThrows(
            ApiException.class,
            () ->
                stayService.createStay(
                    new CreateStayRequest("Lu", "Owner", "SMALL", "2026-12-20", 31)));
    assertEquals(HttpStatus.BAD_REQUEST, badNights.getStatus());
  }

  @Test
  void createStayRejectsWhenCapacityFullForSameKennelType() {
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);

    ApiException ex =
        assertThrows(
            ApiException.class,
            () ->
                stayService.createStay(
                    new CreateStayRequest("Pug", "Owner", "SMALL", "2026-12-26", 1)));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
  }

  @Test
  void cancelStayUpdatesStatusAndRejectsNonBookedOrMissing() {
    Stay booked = buildStay(1L, KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(booked));
    when(stayRepository.save(booked)).thenReturn(booked);

    Stay cancelled = stayService.cancelStay(1L);
    assertEquals(StayStatus.CANCELLED, cancelled.getStatus());

    ApiException alreadyCancelled =
        assertThrows(ApiException.class, () -> stayService.cancelStay(1L));
    assertEquals(HttpStatus.CONFLICT, alreadyCancelled.getStatus());

    when(stayRepository.findById(999L)).thenReturn(Optional.empty());
    ApiException notFound = assertThrows(ApiException.class, () -> stayService.cancelStay(999L));
    assertEquals(HttpStatus.NOT_FOUND, notFound.getStatus());
  }

  @Test
  void rescheduleCalculatesZeroFifteenAndThirtyPercentFeesAndPersistsLogs() {
    // >= 3 days before (2026-12-25 vs 2026-12-20 -> 5 days) => 0 VND
    Stay milo = buildStay(1L, KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(milo));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 27), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(1L)).thenReturn(List.of(new RescheduleLog()));

    RescheduleResponse res0 = stayService.rescheduleStay(1L, "2026-12-27");
    assertEquals(0, res0.fee());
    assertEquals(1, res0.stay().getRescheduleCount());
    assertEquals(0, res0.stay().getTotalFee());

    // 1-2 days before (2026-12-22 vs 2026-12-20 -> 2 days) => 15% of 600_000 = 90_000
    Stay bong = buildStay(2L, KennelType.SMALL, LocalDate.of(2026, 12, 22), 3, 600_000, StayStatus.BOOKED);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 29), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(2L)).thenReturn(List.of(new RescheduleLog()));

    RescheduleResponse res15 = stayService.rescheduleStay(2L, "2026-12-29");
    assertEquals(90_000, res15.fee());
    assertEquals(90_000, res15.stay().getTotalFee());

    // 0 days before (2026-12-20 vs 2026-12-20 -> 0 days) => 30% of 500_000 = 150_000
    // Also verifies LARGE kennel is allowed on 2026-12-26 even when SMALL is full
    Stay lucky = buildStay(3L, KennelType.LARGE, LocalDate.of(2026, 12, 20), 2, 500_000, StayStatus.BOOKED);
    when(stayRepository.findById(3L)).thenReturn(Optional.of(lucky));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(3L)).thenReturn(List.of(new RescheduleLog()));

    RescheduleResponse res30 = stayService.rescheduleStay(3L, "2026-12-26");
    assertEquals(150_000, res30.fee());
    assertEquals(150_000, res30.stay().getTotalFee());

    ArgumentCaptor<RescheduleLog> captor = ArgumentCaptor.forClass(RescheduleLog.class);
    verify(rescheduleLogRepository, org.mockito.Mockito.times(3)).save(captor.capture());
    RescheduleLog lastLog = captor.getAllValues().get(2);
    assertEquals(LocalDate.of(2026, 12, 20), lastLog.getOldDate());
    assertEquals(LocalDate.of(2026, 12, 26), lastLog.getNewDate());
    assertEquals(0, lastLog.getDaysBefore());
    assertEquals(150_000, lastLog.getFee());
    assertEquals(LocalDate.of(2026, 12, 20), lastLog.getRescheduledAt());
  }

  @Test
  void rescheduleEnforcesLimitsCapacityStatusAndDates() {
    Stay stay = buildStay(1L, KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(stay));

    // Same date -> 400
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(1L, "2026-12-25"))
            .getStatus());

    // Past newDate -> 400
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(1L, "2026-12-19"))
            .getStatus());

    // Invalid calendar date -> 400
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(1L, "2026-02-31"))
            .getStatus());

    // Overdue stay (checkInDate < TODAY) -> 409
    Stay overdue = buildStay(10L, KennelType.SMALL, LocalDate.of(2026, 12, 18), 1, 200_000, StayStatus.BOOKED);
    when(stayRepository.findById(10L)).thenReturn(Optional.of(overdue));
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(10L, "2026-12-28"))
            .getStatus());

    // 3rd reschedule -> 409
    stay.setRescheduleCount(2);
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(1L, "2026-12-28"))
            .getStatus());

    // Full capacity same kennel -> 409
    stay.setRescheduleCount(0);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(1L, "2026-12-26"))
            .getStatus());

    // Non-BOOKED stay -> 409
    Stay cancelled = buildStay(4L, KennelType.SMALL, LocalDate.of(2026, 12, 28), 1, 200_000, StayStatus.CANCELLED);
    when(stayRepository.findById(4L)).thenReturn(Optional.of(cancelled));
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(4L, "2026-12-29"))
            .getStatus());
  }

  @Test
  void completeStayAppliesPaw10WithCapAndBlocksPostCompleteActions() {
    // Stay #2: 600_000 totalPrice, 3 nights, 90_000 totalFee -> PAW10 discount 60_000, final 630_000
    Stay bong = buildStay(2L, KennelType.SMALL, LocalDate.of(2026, 12, 29), 3, 600_000, StayStatus.BOOKED);
    bong.setTotalFee(90_000);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    Stay completed = stayService.completeStay(2L, "PAW10");
    assertEquals(StayStatus.COMPLETED, completed.getStatus());
    assertEquals(60_000, completed.getDiscount());
    assertEquals(630_000, completed.getFinalAmount());

    // After COMPLETED -> cancel, reschedule, and complete again all return 409
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.cancelStay(2L)).getStatus());
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.rescheduleStay(2L, "2026-12-30"))
            .getStatus());
    assertEquals(
        HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> stayService.completeStay(2L, null)).getStatus());

    // Cap at 100_000 for high totalPrice (10 nights * 250_000 = 2_500_000 -> 10% = 250_000 -> cap 100_000)
    Stay vip = buildStay(11L, KennelType.LARGE, LocalDate.of(2026, 12, 25), 10, 2_500_000, StayStatus.BOOKED);
    when(stayRepository.findById(11L)).thenReturn(Optional.of(vip));
    Stay completedVip = stayService.completeStay(11L, "PAW10");
    assertEquals(100_000, completedVip.getDiscount());
    assertEquals(2_400_000, completedVip.getFinalAmount());
  }

  @Test
  void completeStayRejectsInvalidCodeAndSingleNightPaw10() {
    Stay oneNight = buildStay(6L, KennelType.SMALL, LocalDate.of(2026, 12, 26), 1, 200_000, StayStatus.BOOKED);
    when(stayRepository.findById(6L)).thenReturn(Optional.of(oneNight));

    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.completeStay(6L, "PAW10")).getStatus());
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.completeStay(6L, "INVALID"))
            .getStatus());

    when(stayRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(
        HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> stayService.completeStay(999L, null)).getStatus());
  }

  @Test
  void dailyReportComputesCapacityAndRevenueAndRejectsInvalidDate() {
    LocalDate date = LocalDate.of(2026, 12, 29);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            date, KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(1L);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            date, KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(2L);

    Stay completed = buildStay(2L, KennelType.SMALL, date, 3, 600_000, StayStatus.COMPLETED);
    completed.setTotalFee(90_000);
    completed.setDiscount(60_000);
    completed.setFinalAmount(630_000);
    when(stayRepository.findByCheckInDateAndStatus(date, StayStatus.COMPLETED))
        .thenReturn(List.of(completed));

    DailyReportResponse report = stayService.getDailyReport("2026-12-29");
    assertEquals(1L, report.capacity().small().used());
    assertEquals(3L, report.capacity().small().available());
    assertEquals(2L, report.capacity().large().used());
    assertEquals(2L, report.capacity().large().available());
    assertEquals(1, report.revenue().completedCount());
    assertEquals(600_000, report.revenue().baseRevenue());
    assertEquals(90_000, report.revenue().rescheduleFeeRevenue());
    assertEquals(60_000, report.revenue().totalDiscount());
    assertEquals(630_000, report.revenue().netRevenue());

    // Missing or invalid date -> 400
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.getDailyReport(null)).getStatus());
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> stayService.getDailyReport("2026-02-31"))
            .getStatus());
  }

  private Stay buildStay(
      Long id, KennelType type, LocalDate checkIn, int nights, int totalPrice, StayStatus status) {
    Stay stay = new Stay();
    stay.setId(id);
    stay.setPetName("Pet" + id);
    stay.setOwnerName("Owner" + id);
    stay.setKennelType(type);
    stay.setCheckInDate(checkIn);
    stay.setNights(nights);
    stay.setTotalPrice(totalPrice);
    stay.setStatus(status);
    stay.setRescheduleCount(0);
    stay.setTotalFee(0);
    return stay;
  }
}
