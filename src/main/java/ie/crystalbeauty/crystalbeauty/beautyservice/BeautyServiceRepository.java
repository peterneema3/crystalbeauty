package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface BeautyServiceRepository
        extends JpaRepository<BeautyService, Long> {

    @Query("select s.professional.id from BeautyService s where s.id = :id")
    Optional<Long> findProfessionalIdForService(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from BeautyService s where s.id = :id")
    Optional<BeautyService> findForDeletion(@Param("id") Long id);
}