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
}
