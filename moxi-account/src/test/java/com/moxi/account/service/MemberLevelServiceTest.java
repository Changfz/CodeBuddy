package com.moxi.account.service;

import com.moxi.account.entity.MemberLevel;
import com.moxi.account.mapper.MemberLevelMapper;
import com.moxi.account.mapper.MemberPointsMapper;
import com.moxi.account.service.impl.MemberLevelServiceImpl;
import com.moxi.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberLevelServiceTest {

    @Mock
    private MemberLevelMapper memberLevelMapper;
    @Mock
    private MemberPointsMapper memberPointsMapper;

    private MemberLevelServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new MemberLevelServiceImpl(memberPointsMapper));
        lenient().doReturn(memberLevelMapper).when(service).getBaseMapper();
    }

    private MemberLevel level(Long id, int no, String upgrade, String discount, String points) {
        MemberLevel l = new MemberLevel();
        l.setId(id);
        l.setStoreId(1L);
        l.setName("第" + no + "档");
        l.setLevelNo(no);
        l.setUpgradeAmount(new BigDecimal(upgrade));
        l.setDiscountRate(new BigDecimal(discount));
        l.setPointsRate(new BigDecimal(points));
        l.setStatus(1);
        return l;
    }

    @Test
    void discountIsZeroWithoutLevel() {
        doReturn(null).when(memberPointsMapper).selectLevelId(9L);
        assertEquals(BigDecimal.ZERO,
                service.discountFor(9L, new BigDecimal("500.00")));
    }

    @Test
    void discountUsesRateAndRoundsToCent() {
        doReturn(3L).when(memberPointsMapper).selectLevelId(9L);
        doReturn(level(3L, 2, "1000", "0.88", "1.5")).when(service).getById(3L);

        // 500 × (1 - 0.88) = 60.00
        assertEquals(new BigDecimal("60.00"),
                service.discountFor(9L, new BigDecimal("500.00")));
        // 333.33 × 0.12 = 39.9996 → 40.00
        assertEquals(new BigDecimal("40.00"),
                service.discountFor(9L, new BigDecimal("333.33")));
    }

    @Test
    void disabledLevelIsTreatedAsNoLevel() {
        MemberLevel off = level(3L, 2, "1000", "0.88", "1.5");
        off.setStatus(0);
        doReturn(3L).when(memberPointsMapper).selectLevelId(9L);
        doReturn(off).when(service).getById(3L);

        assertEquals(BigDecimal.ZERO,
                service.discountFor(9L, new BigDecimal("500.00")));
        assertNull(service.levelOf(9L));
    }

    @Test
    void pointsRoundDownSoNoFreePoint() {
        doReturn(null).when(memberPointsMapper).selectLevelId(9L);
        // 无等级：1 元 1 分，99.99 元只送 99 分
        assertEquals(99, service.pointsFor(9L, new BigDecimal("99.99")));
        // 金额不足 1 元不送分
        assertEquals(0, service.pointsFor(9L, new BigDecimal("0.80")));
    }

    @Test
    void pointsUseLevelRate() {
        doReturn(3L).when(memberPointsMapper).selectLevelId(9L);
        doReturn(level(3L, 2, "1000", "1.00", "1.5")).when(service).getById(3L);
        // 100 × 1.5 = 150
        assertEquals(150, service.pointsFor(9L, new BigDecimal("100.00")));
    }

    @Test
    void upgradeMovesMemberToMatchedLevel() {
        doReturn(null).when(memberPointsMapper).selectLevelId(9L);
        MemberLevel target = level(3L, 2, "1000", "0.88", "1.5");
        doReturn(target).when(service).matchByAmount(null, new BigDecimal("1200.00"));
        doReturn(1).when(memberPointsMapper).setLevel(9L, 3L);

        assertSame(target, service.upgradeIfHigher(9L, new BigDecimal("1200.00")));
        verify(memberPointsMapper).setLevel(9L, 3L);
    }

    @Test
    void upgradeNeverDowngrades() {
        doReturn(4L).when(memberPointsMapper).selectLevelId(9L);
        doReturn(level(4L, 3, "3000", "0.80", "2")).when(service).getById(4L);
        doReturn(level(3L, 2, "1000", "0.88", "1.5"))
                .when(service).matchByAmount(null, new BigDecimal("1200.00"));

        assertNull(service.upgradeIfHigher(9L, new BigDecimal("1200.00")));
        verify(memberPointsMapper, never()).setLevel(any(), any());
    }

    @Test
    void deleteBlockedWhenMembersStillOnLevel() {
        doReturn(level(3L, 2, "1000", "0.88", "1.5")).when(service).getById(3L);
        doReturn(5).when(memberPointsMapper).countByLevel(3L);

        BusinessException e = assertThrows(BusinessException.class, () -> service.delete(3L));
        assertTrue(e.getMessage().contains("5 位会员"));
        verify(service, never()).removeById(3L);
    }

    @Test
    void createRejectsDuplicateLevelNo() {
        doReturn(1L).when(service).count(any());
        MemberLevel in = level(null, 2, "1000", "0.88", "1.5");

        BusinessException e = assertThrows(BusinessException.class, () -> service.create(in));
        assertTrue(e.getMessage().contains("第 2 档已存在"));
    }

    @Test
    void createRejectsDiscountOutOfRange() {
        MemberLevel in = level(null, 2, "1000", "1.20", "1.5");

        BusinessException e = assertThrows(BusinessException.class, () -> service.create(in));
        assertTrue(e.getMessage().contains("折扣率"));
    }

    @Test
    void statsReportsTopDiscountLevel() {
        doReturn(List.of(
                level(1L, 1, "0", "1.00", "1"),
                level(2L, 2, "1000", "0.88", "1.5"),
                level(3L, 3, "3000", "0.80", "2")
        )).when(service).list((Integer) null);

        MemberLevelService.LevelStats s = service.stats(null);
        assertEquals(3, s.getTotal());
        assertEquals(3, s.getActive());
        assertEquals("第3档", s.getTopName());
        assertEquals(0, new BigDecimal("0.80").compareTo(s.getTopDiscount()));
    }
}
