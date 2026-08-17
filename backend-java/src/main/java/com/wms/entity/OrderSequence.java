package com.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "order_sequences")
@NoArgsConstructor
@AllArgsConstructor
public class OrderSequence {

    @EmbeddedId
    private OrderSequenceId id;

    @Column(name = "current_value", nullable = false)
    private Integer currentValue;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}
