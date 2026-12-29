package com.fung.fungry.Repository;

import com.fung.fungry.Model.MenuItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from MenuItem m where m.menuItemId = :menuItemId")
    Optional<MenuItem> findByIdForUpdate(@Param("menuItemId") Long menuItemId);

    List<MenuItem> findByRestaurant_RestaurantId(Long restaurantId, Sort sort);
}
