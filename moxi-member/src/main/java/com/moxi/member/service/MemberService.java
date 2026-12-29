package com.moxi.member.service;

import com.moxi.member.entity.Member;

import java.math.BigDecimal;

/** 会员档案：微信建档、柜台建档、手机号绑定并档与资料修改。 */
public interface MemberService {
    /** 按 openid 查会员。 */
    Member findByOpenid(String openid);

    /** 微信首次登录时新建会员，初始为 0 积分、0 余额、未设等级。 */
    Member create(String openid);

    /** 柜台按手机号建档，生成占位 openid，手机号已存在时拒绝。 */
    Member createByStaff(String phone, Long levelId);

    /** 按 id 查会员，id 为空时返回 null。 */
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

    /**
     * 修改会员档案（手机号、等级）。
     *
     * <p>两个字段都可空，只改传了的那个。手机号换成别人已经占用的号会抛
     * {@code PHONE_EXISTS}——两个活人不能共用一个号。
     *
     * <p>占位档案（{@code openid} 是 {@code staff:旧手机号}）改号时会把占位值一起换掉：
     * 不换的话，这个旧号将来分给新顾客建档时会撞 {@code openid} 唯一键。
     */
    Member updateProfile(Long memberId, String phone, Long levelId);

    /** 条件扣减会员余额，余额不足时返回 false（不会扣成负数）。 */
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
