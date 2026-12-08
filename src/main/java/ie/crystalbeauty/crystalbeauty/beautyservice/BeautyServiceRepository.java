package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BeautyServiceRepository
        extends JpaRepository<BeautyService, Long> {
}