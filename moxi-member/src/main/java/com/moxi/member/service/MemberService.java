package com.moxi.member.service;

import com.moxi.member.entity.Member;

import java.math.BigDecimal;

public interface MemberService {
    Member findByOpenid(String openid);

    Member create(String openid);

    Member createByStaff(String phone, Long levelId);

    Member findById(Long memberId);

    /**
     * 绑定手机号。
     *
     * <p>如果这个号已经被柜台用占位 openid 建的档案占着（顾客先到店建档、后扫码），
     * 就把柜台那份的业务数据并进当前这份，再删掉占位档案。
     *
     * <p>保留当前这份而不是柜台那份，是因为当前这份的 openid 是真的——
     * 反过来保留占位档案的话，顾客下次扫码登录又会新建一份空档案，等于白并。
     *
     * @throws com.moxi.common.BusinessException 手机号属于另一个真实会员时
     */
    BindResult bindPhoneOrMerge(Long memberId, String phone);

    boolean deductBalance(Long memberId, BigDecimal amount);

    /**
     * 绑定结果。
     *
     * @param member 绑定后的档案
     * @param merged 为真表示并过档：顾客原先在柜台建的卡已经找回来了
     */
    record BindResult(Member member, boolean merged) {
    }
}
