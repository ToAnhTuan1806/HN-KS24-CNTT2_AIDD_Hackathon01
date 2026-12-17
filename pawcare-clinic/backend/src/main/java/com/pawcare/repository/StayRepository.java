package com.pawcare.repository;

import com.pawcare.entity.KennelType;
import com.pawcare.entity.Stay;
import com.pawcare.entity.StayStatus;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StayRepository extends JpaRepository<Stay, Long> {
  @Query("""
      SELECT s FROM Stay s
      WHERE (:status IS NULL OR s.status = :status)
        AND (:petName IS NULL OR LOWER(s.petName) LIKE LOWER(CONCAT('%', :petName, '%')))
      ORDER BY s.id ASC
      """)
  List<Stay> searchStays(
      @Param("petName") String petName,
      @Param("status") StayStatus status);

  long countByCheckInDateAndKennelTypeAndStatus(
      LocalDate checkInDate, KennelType kennelType, StayStatus status);

  List<Stay> findByCheckInDateAndStatus(LocalDate checkInDate, StayStatus status);
}
