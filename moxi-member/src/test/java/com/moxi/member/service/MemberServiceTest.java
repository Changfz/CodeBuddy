package com.moxi.member.service;

import com.moxi.common.BusinessException;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.mapper.MemberMergeMapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.moxi.member.service.impl.MemberServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {
    /** 纯单测没有 MyBatis 容器，LambdaQueryWrapper 要用到表信息缓存，手工灌一次。 */
    @org.junit.jupiter.api.BeforeAll
    static void primeTableInfo() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Member.class);
    }

    @Mock
    private MemberMapper mapper;
    @Mock
    private MemberMergeMapper mergeMapper;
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

    /* ---------- 绑手机号时并档 ---------- */

    private Member member(Long id, String openid, String phone) {
        Member m = new Member();
        m.setId(id);
        m.setOpenid(openid);
        m.setPhone(phone);
        m.setPoints(0);
        m.setLevelId(0L);
        m.setBalance(BigDecimal.ZERO);
        return m;
    }

    @Test
    void bindPhoneBindsWhenNumberIsFree() {
        Member self = member(1L, "openid-real", null);
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(null).when(spy).getOne(any());
        doReturn(true).when(spy).update(any());

        MemberService.BindResult result = spy.bindPhoneOrMerge(1L, "13800000001");

        assertFalse(result.merged());
        assertEquals(1L, result.member().getId());
        verify(mergeMapper, never()).moveMemberCards(anyLong(), anyLong());
    }

    @Test
    void bindPhoneMergesCounterArchive() {
        Member self = member(1L, "openid-real", null);
        Member counter = member(2L, "staff:13800000001", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(counter).when(spy).getOne(any());
        doReturn(true).when(spy).removeById(2L);
        doReturn(true).when(spy).update(any());

        MemberService.BindResult result = spy.bindPhoneOrMerge(1L, "13800000001");

        assertTrue(result.merged());
        // 卡和订单都挂在柜台档案上，要搬过来
        verify(mergeMapper).moveMemberCards(2L, 1L);
        verify(mergeMapper).moveOrders(2L, 1L);
        verify(mergeMapper).moveTransactions(2L, 1L);
        // 占位档案必须删掉，手机号唯一键才腾得出来
        verify(spy).removeById(2L);
    }

    @Test
    void bindPhoneRejectsOtherRealMember() {
        Member self = member(1L, "openid-real", null);
        Member other = member(2L, "openid-someone-else", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(other).when(spy).getOne(any());

        assertThrows(BusinessException.class, () -> spy.bindPhoneOrMerge(1L, "13800000001"));
        // 真冲突不能并，动了就是把人家的卡搬走
        verify(mergeMapper, never()).moveMemberCards(anyLong(), anyLong());
        verify(spy, never()).removeById(anyLong());
    }

    @Test
    void bindPhoneIsIdempotentWhenAlreadyOwnNumber() {
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(self).when(spy).getOne(any());
        doReturn(true).when(spy).update(any());

        MemberService.BindResult result = spy.bindPhoneOrMerge(1L, "13800000001");

        assertFalse(result.merged());
        verify(mergeMapper, never()).moveMemberCards(anyLong(), anyLong());
    }

    @Test
    void bindPhoneRejectsBadFormat() {
        MemberServiceImpl spy = spy(service);
        assertThrows(BusinessException.class, () -> spy.bindPhoneOrMerge(1L, "12345"));
        verify(mergeMapper, never()).moveMemberCards(anyLong(), anyLong());
    }

    @Test
    void bindPhoneRejectsMissingMember() {
        MemberServiceImpl spy = spy(service);
        doReturn(null).when(spy).getById(9L);
        assertThrows(BusinessException.class, () -> spy.bindPhoneOrMerge(9L, "13800000001"));
    }

    /** LambdaUpdateWrapper 的 set 值都收在参数表里，取出来看设了哪些字段。 */
    private static java.util.Collection<Object> setValues(Object wrapper) {
        return ((com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Member>) wrapper)
                .getParamNameValuePairs().values();
    }

    /* ---------- 改档案 ---------- */

    @Test
    void updateProfileChangesPhone() {
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(null).when(spy).getOne(any());
        doReturn(true).when(spy).update(any());

        spy.updateProfile(1L, "13900000002", null);

        verify(spy).update(argThat((Wrapper<Member> w) ->
                setValues(w).contains("13900000002")));
    }

    @Test
    void updateProfileRotatesPlaceholderOpenid() {
        // 占位档案的 openid 是按旧号造的，改号必须一起换，否则旧号分给新人建档会撞唯一键
        Member self = member(1L, "staff:13800000001", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(null).when(spy).getOne(any());
        doReturn(true).when(spy).update(any());

        spy.updateProfile(1L, "13900000002", null);

        verify(spy).update(argThat((Wrapper<Member> w) ->
                setValues(w).contains("staff:13900000002")));
    }

    @Test
    void updateProfileKeepsRealOpenid() {
        // 真 openid 是微信给的，跟手机号无关，不能动
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(null).when(spy).getOne(any());
        doReturn(true).when(spy).update(any());

        spy.updateProfile(1L, "13900000002", null);

        verify(spy).update(argThat((Wrapper<Member> w) ->
                setValues(w).stream().noneMatch(v -> String.valueOf(v).startsWith("staff:"))));
    }

    @Test
    void updateProfileRejectsTakenPhone() {
        Member self = member(1L, "openid-real", "13800000001");
        Member other = member(2L, "openid-other", "13900000002");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(other).when(spy).getOne(any());

        assertThrows(BusinessException.class, () -> spy.updateProfile(1L, "13900000002", null));
        verify(spy, never()).update(any());
    }

    @Test
    void updateProfileRejectsBadPhone() {
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);

        assertThrows(BusinessException.class, () -> spy.updateProfile(1L, "12345", null));
        verify(spy, never()).update(any());
    }

    @Test
    void updateProfileChangesLevelOnly() {
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(true).when(spy).update(any());

        spy.updateProfile(1L, null, 3L);

        verify(spy).update(argThat((Wrapper<Member> w) ->
                setValues(w).contains(3L)
                        // 没传手机号，就不该有字符串值混进 set
                        && setValues(w).stream().noneMatch(v -> v instanceof String)));
        // 没传手机号就不该去查号有没有被占
        verify(spy, never()).getOne(any());
    }

    @Test
    void updateProfileKeepsPhoneWhenSameValue() {
        // 传了但没变，不该重复写也不该查重
        Member self = member(1L, "openid-real", "13800000001");
        MemberServiceImpl spy = spy(service);
        doReturn(self).when(spy).getById(1L);
        doReturn(true).when(spy).update(any());

        spy.updateProfile(1L, "13800000001", null);

        verify(spy, never()).getOne(any());
    }

    @Test
    void updateProfileRejectsMissingMember() {
        MemberServiceImpl spy = spy(service);
        doReturn(null).when(spy).getById(9L);

        assertThrows(BusinessException.class, () -> spy.updateProfile(9L, "13800000001", null));
        verify(spy, never()).update(any());
    }
}
