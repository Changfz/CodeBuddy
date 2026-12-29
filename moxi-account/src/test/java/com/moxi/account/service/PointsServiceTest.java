package com.moxi.account.service;

import com.moxi.account.entity.PointsLog;
import com.moxi.account.mapper.MemberPointsMapper;
import com.moxi.account.mapper.PointsLogMapper;
import com.moxi.account.service.impl.PointsServiceImpl;
import com.moxi.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PointsServiceTest {

    @Mock
    private PointsLogMapper pointsLogMapper;
    @Mock
    private MemberPointsMapper memberPointsMapper;
    @Mock
    private MemberLevelService memberLevelService;

    private PointsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new PointsServiceImpl(memberPointsMapper, memberLevelService));
        lenient().doReturn(pointsLogMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(PointsLog.class));
    }

    @Test
    void gainWritesLogWithBeforeAndAfter() {
        doReturn(100).when(memberLevelService).pointsFor(9L, new BigDecimal("100.00"));
        doReturn(20).when(memberPointsMapper).selectPoints(9L);
        doReturn(1).when(memberPointsMapper).addPoints(9L, 100);

        PointsLog log = service.gainOnConsume(9L, new BigDecimal("100.00"),
                "MO001", "消费送积分", "小艾");

        assertEquals(100, log.getChangePoints());
        assertEquals(20, log.getBeforePoints());
        assertEquals(120, log.getAfterPoints());
        assertEquals("CONSUME_GAIN", log.getBizType());
        assertEquals("MO001", log.getBizNo());
        assertTrue(log.getRemark().contains("小艾"));
    }

    @Test
    void gainSkippedWhenNoPointsEarned() {
        doReturn(0).when(memberLevelService).pointsFor(9L, new BigDecimal("0.50"));

        assertNull(service.gainOnConsume(9L, new BigDecimal("0.50"), "MO002", "消费送积分", null));
        verify(memberPointsMapper, never()).addPoints(any(), anyInt());
    }

    @Test
    void gainSkippedWithoutMember() {
        assertNull(service.gainOnConsume(null, new BigDecimal("100.00"), "MO003", "x", null));
        verifyNoInteractions(memberPointsMapper);
    }

    @Test
    void adjustRejectsZero() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.adjust(9L, 0, "手滑", "店长"));
        assertTrue(e.getMessage().contains("不能为 0"));
    }

    @Test
    void adjustRejectsOverdraft() {
        doReturn(10).when(memberPointsMapper).selectPoints(9L);
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.adjust(9L, -30, "扣错分", "店长"));
        assertTrue(e.getMessage().contains("积分不足"));
        verify(memberPointsMapper, never()).addPoints(any(), anyInt());
    }

    @Test
    void adjustDeductsWithinBalance() {
        doReturn(50).when(memberPointsMapper).selectPoints(9L);
        doReturn(1).when(memberPointsMapper).addPoints(9L, -30);

        PointsLog log = service.adjust(9L, -30, "退单补扣", "店长");
        assertEquals(-30, log.getChangePoints());
        assertEquals(20, log.getAfterPoints());
    }

    @Test
    void revokeTakesBackConsumedPoints() {
        PointsLog origin = new PointsLog();
        origin.setId(1L);
        origin.setMemberId(9L);
        origin.setStoreId(1L);
        origin.setChangePoints(100);
        origin.setBizType("CONSUME_GAIN");
        origin.setBizNo("MO001");

        doReturn(origin).when(service).getOne(any());
        doReturn(0L).when(service).count(any());
        doReturn(120).when(memberPointsMapper).selectPoints(9L);
        doReturn(1).when(memberPointsMapper).addPoints(9L, -100);

        assertEquals(100, service.revokeByBizNo(9L, "MO001", "整单退款"));
        verify(service).save(argThat((PointsLog l) ->
                l.getChangePoints() == -100 && "CONSUME_GAIN_REVOKE".equals(l.getBizType())));
    }

    @Test
    void revokeCapsAtCurrentBalance() {
        PointsLog origin = new PointsLog();
        origin.setId(1L);
        origin.setMemberId(9L);
        origin.setStoreId(1L);
        origin.setChangePoints(100);
        origin.setBizType("CONSUME_GAIN");
        origin.setBizNo("MO001");

        doReturn(origin).when(service).getOne(any());
        doReturn(0L).when(service).count(any());
        // 会员已经把积分花掉一部分，只剩 30 分
        doReturn(30).when(memberPointsMapper).selectPoints(9L);
        doReturn(1).when(memberPointsMapper).addPoints(9L, -30);

        assertEquals(30, service.revokeByBizNo(9L, "MO001", "整单退款"));
        verify(memberPointsMapper).addPoints(9L, -30);
    }

    @Test
    void revokeIsIdempotent() {
        PointsLog origin = new PointsLog();
        origin.setId(1L);
        origin.setMemberId(9L);
        origin.setChangePoints(100);
        origin.setBizType("CONSUME_GAIN");
        origin.setBizNo("MO001");
        doReturn(origin).when(service).getOne(any());
        doReturn(1L).when(service).count(any());

        assertEquals(0, service.revokeByBizNo(9L, "MO001", "整单退款"));
        verify(memberPointsMapper, never()).addPoints(any(), anyInt());
    }

    @Test
    void revokeWithoutOriginDoesNothing() {
        doReturn(null).when(service).getOne(any());
        assertEquals(0, service.revokeByBizNo(9L, "MO999", "整单退款"));
        verify(memberPointsMapper, never()).addPoints(any(), anyInt());
    }

    @Test
    void statsCombineMemberTotalsAndMonthGain() {
        doReturn(6).when(memberPointsMapper).countMembers();
        doReturn(880L).when(memberPointsMapper).sumPoints();
        doReturn(120).when(pointsLogMapper).sumGain(eq(1L), any(), any());

        PointsService.PointsStats s = service.stats(null);
        assertEquals(6, s.getMemberCount());
        assertEquals(880L, s.getTotalPoints());
        assertEquals(120, s.getMonthGain());
    }
}
