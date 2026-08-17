package com.wms.util;

import com.wms.common.BusinessException;
import com.wms.repository.OrderSequenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("业务单号生成器")
class OrderNumberGeneratorTest {

    private static final String INBOUND_TYPE = "IN";
    private static final String OUTBOUND_TYPE = "OUT";
    private static final String DAILY_LIMIT_MESSAGE_SUFFIX = "单数量已达到999张上限";

    @Mock
    private OrderSequenceRepository orderSequenceRepository;

    private OrderNumberGenerator orderNumberGenerator;

    @BeforeEach
    void setUp() {
        orderNumberGenerator = new OrderNumberGenerator(orderSequenceRepository);
    }

    @ParameterizedTest(name = "序列号 {0} 生成 IN-yyyyMMdd-{1}")
    @CsvSource({"1, 001", "7, 007", "42, 042", "999, 999"})
    @DisplayName("入库单号按 IN-YYYYMMDD-XXX 格式生成，流水号补零到三位")
    void shouldGenerateInboundOrderNoWithZeroPaddedSequence(long sequence, String expectedTail) {
        when(orderSequenceRepository.currentConnectionSequence()).thenReturn(sequence);

        String orderNo = orderNumberGenerator.nextInboundOrderNo();

        assertEquals("IN-" + today() + "-" + expectedTail, orderNo);
        verify(orderSequenceRepository).increment(INBOUND_TYPE, LocalDate.now());
    }

    @Test
    @DisplayName("出库单号按 OUT-YYYYMMDD-XXX 格式生成，并使用出库序列")
    void shouldGenerateOutboundOrderNoWithOutboundSequence() {
        when(orderSequenceRepository.currentConnectionSequence()).thenReturn(12L);

        String orderNo = orderNumberGenerator.nextOutboundOrderNo();

        assertEquals("OUT-" + today() + "-012", orderNo);
        verify(orderSequenceRepository).increment(OUTBOUND_TYPE, LocalDate.now());
    }

    @ParameterizedTest(name = "序列号 {0}")
    @CsvSource({"0", "1000"})
    @DisplayName("入库序列号越界时提示当日单量上限")
    void shouldRejectInboundSequenceOutOfRange(long sequence) {
        when(orderSequenceRepository.currentConnectionSequence()).thenReturn(sequence);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> orderNumberGenerator.nextInboundOrderNo());

        assertEquals(400, exception.getCode());
        assertEquals("今日入库" + DAILY_LIMIT_MESSAGE_SUFFIX, exception.getMessage());
    }

    @Test
    @DisplayName("出库序列号越界时提示出库单量上限")
    void shouldRejectOutboundSequenceOutOfRange() {
        when(orderSequenceRepository.currentConnectionSequence()).thenReturn(1000L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> orderNumberGenerator.nextOutboundOrderNo());

        assertEquals(400, exception.getCode());
        assertEquals("今日出库" + DAILY_LIMIT_MESSAGE_SUFFIX, exception.getMessage());
    }

    @Test
    @DisplayName("序列递增触发唯一约束冲突时转换为业务异常，且不再读取序列值")
    void shouldTranslateDataIntegrityViolationIntoBusinessException() {
        doThrow(new DataIntegrityViolationException("current_value 超出范围"))
                .when(orderSequenceRepository).increment(INBOUND_TYPE, LocalDate.now());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> orderNumberGenerator.nextInboundOrderNo());

        assertEquals(400, exception.getCode());
        assertEquals("今日入库" + DAILY_LIMIT_MESSAGE_SUFFIX, exception.getMessage());
        verify(orderSequenceRepository, never()).currentConnectionSequence();
    }

    private String today() {
        return LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
    }
}
