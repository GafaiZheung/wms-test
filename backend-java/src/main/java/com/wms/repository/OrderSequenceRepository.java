package com.wms.repository;

import com.wms.entity.OrderSequence;
import com.wms.entity.OrderSequenceId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;

@Repository
public interface OrderSequenceRepository extends JpaRepository<OrderSequence, OrderSequenceId> {

    @Modifying
    @Query(value = """
            INSERT INTO order_sequences(order_type, biz_date, current_value)
            VALUES (:orderType, :bizDate, LAST_INSERT_ID(1))
            ON DUPLICATE KEY UPDATE current_value = LAST_INSERT_ID(current_value + 1)
            """, nativeQuery = true)
    void increment(@Param("orderType") String orderType, @Param("bizDate") LocalDate bizDate);

    @Query(value = "SELECT LAST_INSERT_ID()", nativeQuery = true)
    long currentConnectionSequence();
}
