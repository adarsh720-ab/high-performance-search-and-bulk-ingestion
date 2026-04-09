package com.optimization.repository.jpa;

import com.optimization.entity.OrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.stream.Stream;

@Repository
public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    /**
     * Stream-based fetch for bulk sync — avoids loading millions of records
     * into memory at once. Used by the bulk sync service.
     *
     * IMPORTANT: Must be used inside a @Transactional method with a read-only
     * transaction. The Stream is backed by the DB cursor and must be closed.
     *
     * For truly massive tables (10M+ records), consider using pagination:
     * findAll(Pageable pageable) in a loop instead.
     */
    @Query("SELECT o FROM OrderEntity o")
    Stream<OrderEntity> streamAll();
}
