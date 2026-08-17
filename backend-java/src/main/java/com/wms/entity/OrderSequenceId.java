package com.wms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;

@Data
@Embeddable
@NoArgsConstructor
@AllArgsConstructor
public class OrderSequenceId implements Serializable {

    @Column(name = "order_type", length = 10, nullable = false)
    private String orderType;

    @Column(name = "biz_date", nullable = false)
    private LocalDate bizDate;
}
