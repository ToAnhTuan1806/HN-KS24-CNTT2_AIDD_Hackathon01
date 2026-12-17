package com.pawcare.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.entity.KennelType;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import com.pawcare.exception.ApiException;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class StayServiceTest {
  @Mock private StayRepository stayRepository;

  private StayService stayService;

  @BeforeEach
  void setUp() {
    stayService = new StayService(stayRepository, "2026-12-20");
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
    Stay booked = new Stay();
    booked.setId(1L);
    booked.setStatus(StayStatus.BOOKED);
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
}
