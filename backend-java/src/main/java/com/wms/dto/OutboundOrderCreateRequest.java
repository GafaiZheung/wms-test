package com.wms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class OutboundOrderCreateRequest {

    @NotBlank(message = "客户名称不能为空")
    @Size(max = 200, message = "客户名称不能超过200个字符")
    private String customerName;

    @NotEmpty(message = "出库明细不能为空")
    @Size(max = 100, message = "单次出库明细不能超过100行")
    @Valid
    private List<OutboundItemRequest> items;

    @Data
    public static class OutboundItemRequest {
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
