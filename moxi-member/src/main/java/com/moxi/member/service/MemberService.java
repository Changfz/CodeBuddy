package com.moxi.member.service;

import com.moxi.member.entity.Member;

import java.math.BigDecimal;

public interface MemberService {
    Member findByOpenid(String openid);

    Member create(String openid);

    Member createByStaff(String phone, Long levelId);

    Member findById(Long memberId);

    boolean bindPhone(Long memberId, String phone);

    boolean deductBalance(Long memberId, BigDecimal amount);
}
