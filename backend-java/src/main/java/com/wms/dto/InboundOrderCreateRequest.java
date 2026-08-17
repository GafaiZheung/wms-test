package com.wms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 入库单创建请求 — 候选人需要实现对应的 Controller 和 Service
 */
@Data
public class InboundOrderCreateRequest {

    @NotBlank(message = "供应商名称不能为空")
    @Size(max = 200, message = "供应商名称不能超过200个字符")
    private String supplierName;

    @NotEmpty(message = "入库明细不能为空")
    @Size(max = 100, message = "单次入库明细不能超过100行")
    @Valid
    private List<InboundItemRequest> items;

    @Data
    public static class InboundItemRequest {
        @NotNull(message = "商品ID不能为空")
        @Min(value = 1, message = "商品ID必须大于0")
        private Long productId;

        @NotNull(message = "数量不能为空")
        @Min(value = 1, message = "数量必须大于0")
        private Long quantity;

        @NotBlank(message = "库位编码不能为空")
        @Size(max = 50, message = "库位编码不能超过50个字符")
        private String locationCode;
    }
}
