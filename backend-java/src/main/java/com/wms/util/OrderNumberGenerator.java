package com.wms.util;

import com.wms.common.BusinessException;
import com.wms.repository.OrderSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 业务单号生成工具。
 *
 * <p>流水号通过数据库原子递增产生，调用方必须已经开启事务，确保取号和业务数据一起提交或回滚。</p>
 */
@Component
@RequiredArgsConstructor
public class OrderNumberGenerator {

    private static final String INBOUND_TYPE = "IN";
    private static final String INBOUND_PREFIX = "IN-";
    private static final String OUTBOUND_TYPE = "OUT";
    private static final String OUTBOUND_PREFIX = "OUT-";
    private static final int MAX_DAILY_SEQUENCE = 999;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final OrderSequenceRepository orderSequenceRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextInboundOrderNo() {
        return nextOrderNo(INBOUND_TYPE, INBOUND_PREFIX, "入库");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextOutboundOrderNo() {
        return nextOrderNo(OUTBOUND_TYPE, OUTBOUND_PREFIX, "出库");
    }

    private String nextOrderNo(String orderType, String prefix, String orderName) {
        LocalDate today = LocalDate.now();
        try {
            // INSERT ... ON DUPLICATE KEY UPDATE 在数据库内原子递增，并把结果写入连接级 LAST_INSERT_ID。
            orderSequenceRepository.increment(orderType, today);
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessException("今日" + orderName + "单数量已达到999张上限");
        }

        // 必须处于调用方事务中，确保递增和读取使用同一个数据库连接。
        long sequence = orderSequenceRepository.currentConnectionSequence();
        if (sequence < 1 || sequence > MAX_DAILY_SEQUENCE) {
            throw new BusinessException("今日" + orderName + "单数量已达到999张上限");
        }
        return prefix + today.format(DATE_FORMAT) + "-" + String.format("%03d", sequence);
    }
}
