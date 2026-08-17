package com.wms.controller;

import com.wms.common.ApiResponse;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import com.wms.service.OutboundOrderLockService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/outbound-orders")
@RequiredArgsConstructor
public class OutboundOrderController {

    private final OutboundOrderLockService outboundOrderLockService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OutboundOrderResponse> createOutboundOrder(
            @Valid @RequestBody OutboundOrderCreateRequest request) {
        return ApiResponse.created("出库单创建成功",
                outboundOrderLockService.createOutboundOrder(request));
    }
}
