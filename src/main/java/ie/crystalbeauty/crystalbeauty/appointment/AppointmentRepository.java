package ie.crystalbeauty.crystalbeauty.appointment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Pageable;
import java.time.Instant;

public interface AppointmentRepository
        extends JpaRepository<Appointment, Long> {

    @Query("""
        select count(a)
        from Appointment a
        where a.professional.id = :professionalId
          and a.startTime < :endTime
          and a.endTime > :startTime
          and (
              a.status = :confirmed
              or a.status = :completed
              or (
                  a.status = :pending
                  and (
                      a.holdExpiresAt is null
                      or a.holdExpiresAt > :now
                  )
              )
          )
        """)
    long countOverlapping(
            @Param("professionalId") Long professionalId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime,
            @Param("now") Instant now,
            @Param("confirmed") AppointmentStatus confirmed,
            @Param("completed") AppointmentStatus completed,
            @Param("pending") AppointmentStatus pending);
    List<Appointment> findByCustomerAccount_EmailOrderByStartTimeDesc(
            String email);

    long countByBeautyService_Id(Long serviceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findForPayment(@Param("id") Long id);

    @Query("""
        select (count(a) > 0) from Appointment a
        where a.customerAccount.id = :accountId
          and a.status = :status
          and a.endTime < :now
          and lower(trim(a.beautyService.name)) = 'botox'
        """)
    boolean hasCompletedBotox(@Param("accountId") Long accountId,
                              @Param("status") AppointmentStatus status,
                              @Param("now") Instant now);

    @Query("""
        select a.id from Appointment a
        where a.id > :afterId
          and a.status = :pending
          and (a.holdExpiresAt <= :now or a.startTime <= :now)
        order by a.id
        """)
    List<Long> findExpiredReservationIds(@Param("afterId") Long afterId,
                                         @Param("now") Instant now, @Param("pending") AppointmentStatus pending,
                                         Pageable pageable);
}