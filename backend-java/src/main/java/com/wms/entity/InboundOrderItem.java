package com.wms.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * 入库单明细 — 候选人需要实现
 */
@Entity
@Table(name = "inbound_order_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InboundOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false)
    private Long quantity;

    @Column(name = "location_id", nullable = false)
    private Long locationId;

    @Column(name = "product_sku", nullable = false, length = 50)
    private String productSku;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(name = "location_code", nullable = false, length = 50)
    private String locationCode;
}
