package com.moxi.member.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.MemberService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class MemberServiceImpl extends ServiceImpl<MemberMapper, Member> implements MemberService {

    @Override
    public Member findByOpenid(String openid) {
        return this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getOpenid, openid));
    }

    @Override
    public Member create(String openid) {
        Member member = new Member();
        member.setOpenid(openid);
        member.setStoreId(1L);
        member.setLevelId(0L);
        member.setPoints(0);
        member.setBalance(BigDecimal.ZERO);
        member.setVersion(0);
        this.save(member);
        return member;
    }

    @Override
    public Member findById(Long memberId) {
        if (memberId == null) {
            return null;
        }
        return this.getById(memberId);
    }

    @Override
    public Member createByStaff(String phone, Long levelId) {
        if (phone == null || !phone.matches("1[3-9]\\d{9}")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "手机号格式不正确");
        }
        Member exists = this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getPhone, phone));
        if (exists != null) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS, "该手机号已建档，会员号 #" + exists.getId());
        }
        Member member = new Member();
        // 微信登录时 openid 由微信给；前台建档的人还没扫过码，但这一列非空且唯一，
        // 所以造一个占位值。前缀带冒号，不会和真 openid 撞。
        member.setOpenid("staff:" + phone);
        member.setPhone(phone);
        member.setStoreId(1L);
        member.setLevelId(levelId == null ? 0L : levelId);
        member.setPoints(0);
        member.setBalance(BigDecimal.ZERO);
        member.setVersion(0);
        this.save(member);
        return member;
    }

    @Override
    public boolean bindPhone(Long memberId, String phone) {
        Member exists = this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getPhone, phone));
        if (exists != null && !exists.getId().equals(memberId)) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId)
                .eq(Member::getVersion, 0)
                .set(Member::getPhone, phone)
                .set(Member::getVersion, 1);
        boolean updated = this.update(wrapper);
        if (!updated) {
            throw new BusinessException(ErrorCode.INTERNAL, "该会员已绑定手机号");
        }
        return true;
    }

    @Override
    public boolean deductBalance(Long memberId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR);
        }
        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId)
                .ge(Member::getBalance, amount)
                .setSql("balance = balance - " + amount.toPlainString())
                .setSql("version = version + 1");
        return this.update(wrapper);
    }
}
