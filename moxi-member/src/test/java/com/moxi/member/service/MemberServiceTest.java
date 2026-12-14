package com.moxi.member.service;

import com.moxi.common.BusinessException;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.impl.MemberServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {
    @Mock
    private MemberMapper mapper;
    @InjectMocks
    private MemberServiceImpl service;

    @Test
    void deductBalanceRejectsNonPositiveAmount() {
        assertThrows(BusinessException.class,
                () -> service.deductBalance(1L, BigDecimal.ZERO));
        verify(mapper, never()).update(any());
    }

    @Test
    void createSetsDefaults() {
        when(mapper.insert(any(Member.class))).thenReturn(1);
        MemberServiceImpl spy = spy(service);
        doReturn(mapper).when(spy).getBaseMapper();
        Member member = spy.create("openid-1");
        assertEquals("openid-1", member.getOpenid());
        assertEquals(1L, member.getStoreId());
        assertEquals(BigDecimal.ZERO, member.getBalance());
        assertEquals(0, member.getVersion());
    }

    @Test
    void createByStaffRejectsBadPhone() {
        assertThrows(BusinessException.class, () -> service.createByStaff("12345", 0L));
        assertThrows(BusinessException.class, () -> service.createByStaff(null, 0L));
        // 格式不对时不该碰库
        verify(mapper, never()).insert(any(Member.class));
    }

    @Test
    void createByStaffRejectsDuplicatePhone() {
        Member exists = new Member();
        exists.setId(7L);
        exists.setPhone("13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(exists).when(spy).getOne(any());

        BusinessException e = assertThrows(BusinessException.class,
                () -> spy.createByStaff("13800000001", 0L));
        // 提示里带上已有会员号，店员才好把顾客领到正确的档案上
        assertTrue(e.getMessage().contains("#7"));
        verify(mapper, never()).insert(any(Member.class));
    }

    @Test
    void createByStaffUsesPlaceholderOpenid() {
        when(mapper.insert(any(Member.class))).thenReturn(1);
        MemberServiceImpl spy = spy(service);
        doReturn(mapper).when(spy).getBaseMapper();
        doReturn(null).when(spy).getOne(any());

        Member member = spy.createByStaff("13800000001", 3L);

        // openid 列 NOT NULL 且唯一，前台建档的人还没扫码，只能用占位值
        assertEquals("staff:13800000001", member.getOpenid());
        assertEquals("13800000001", member.getPhone());
        assertEquals(3L, member.getLevelId());
        assertEquals(0, member.getPoints());
        assertEquals(BigDecimal.ZERO, member.getBalance());
        verify(mapper).insert(any(Member.class));
    }

    @Test
    void createByStaffDefaultsToLevelZero() {
        when(mapper.insert(any(Member.class))).thenReturn(1);
        MemberServiceImpl spy = spy(service);
        doReturn(mapper).when(spy).getBaseMapper();
        doReturn(null).when(spy).getOne(any());

        Member member = spy.createByStaff("13800000001", null);

        assertEquals(0L, member.getLevelId());
    }
}
