package com.moxi.member.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.mapper.MemberMergeMapper;
import com.moxi.member.service.MemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** 会员档案：微信建档、柜台建档、手机号绑定并档及资料修改。 */
@Service
public class MemberServiceImpl extends ServiceImpl<MemberMapper, Member> implements MemberService {

    private static final Logger log = LoggerFactory.getLogger(MemberServiceImpl.class);

    /** 柜台建档时 openid 的占位前缀，真 openid 不会带冒号。 */
    private static final String STAFF_OPENID_PREFIX = "staff:";

    private final MemberMergeMapper mergeMapper;

    public MemberServiceImpl(MemberMergeMapper mergeMapper) {
        this.mergeMapper = mergeMapper;
    }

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
        log.info("微信会员新建：会员 {} 门店 {}", member.getId(), member.getStoreId());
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
            log.warn("柜台建档失败：手机号 {} 已建档，对应会员 #{}", maskPhone(phone), exists.getId());
            throw new BusinessException(ErrorCode.PHONE_EXISTS, "该手机号已建档，会员号 #" + exists.getId());
        }
        Member member = new Member();
        // 微信登录时 openid 由微信给；前台建档的人还没扫过码，但这一列非空且唯一，
        // 所以造一个占位值。前缀带冒号，不会和真 openid 撞。
        member.setOpenid(STAFF_OPENID_PREFIX + phone);
        member.setPhone(phone);
        member.setStoreId(1L);
        member.setLevelId(levelId == null ? 0L : levelId);
        member.setPoints(0);
        member.setBalance(BigDecimal.ZERO);
        member.setVersion(0);
        this.save(member);
        log.info("柜台建档会员：会员 {} 手机号 {} 初始等级 {}",
                member.getId(), maskPhone(phone), member.getLevelId());
        return member;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BindResult bindPhoneOrMerge(Long memberId, String phone) {
        if (phone == null || !phone.matches("1[3-9]\\d{9}")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "手机号格式不正确");
        }
        Member self = this.getById(memberId);
        if (self == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在");
        }
        Member holder = this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getPhone, phone));

        if (holder == null || holder.getId().equals(memberId)) {
            // 号没人占，或本来就是自己的——直接写到自己身上
            bindToSelf(memberId, phone);
            Member bound = this.getById(memberId);
            log.info("会员绑定手机号：会员 {} 绑定手机号 {}", memberId, maskPhone(phone));
            return new BindResult(bound, false);
        }
        if (holder.getOpenid() == null || !holder.getOpenid().startsWith(STAFF_OPENID_PREFIX)) {
            // 对方是别的真实会员，这是真冲突，不能并
            log.warn("会员绑定手机号失败：会员 {} 目标手机号 {} 已被会员 {} 占用",
                    memberId, maskPhone(phone), holder.getId());
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }

        // 对方是柜台用占位 openid 建的档案：数据并到当前这份，再删掉占位档案。
        // 保留当前这份是因为它的 openid 是真的，下次扫码登录才找得到人；
        // 反过来保留占位档案的话，顾客下次登录又会新建一份空档案，白并一次。
        log.info("会员并档：会员 {} 绑定手机号 {}，占位档案 {}（积分 {}，余额 {}）并入当前档案（原积分 {}，余额 {}）",
                memberId, maskPhone(phone), holder.getId(),
                holder.getPoints() == null ? 0 : holder.getPoints(),
                holder.getBalance() == null ? BigDecimal.ZERO : holder.getBalance(),
                self.getPoints() == null ? 0 : self.getPoints(),
                self.getBalance() == null ? BigDecimal.ZERO : self.getBalance());
        mergeInto(holder, self);
        bindToSelf(memberId, phone);
        Member merged = this.getById(memberId);
        log.info("会员绑定手机号并档完成：会员 {} 手机号 {}，合并后积分 {}，余额 {}",
                memberId, maskPhone(phone), merged.getPoints(), merged.getBalance());
        return new BindResult(merged, true);
    }

    private void bindToSelf(Long memberId, String phone) {
        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId)
                .set(Member::getPhone, phone)
                .setSql("version = version + 1");
        if (!this.update(wrapper)) {
            log.error("会员 {} 绑定手机号 {} 失败：更新未命中或版本冲突",
                    memberId, maskPhone(phone));
            throw new BusinessException(ErrorCode.INTERNAL, "手机号绑定失败");
        }
    }

    /**
     * 把 {@code source}（占位档案）上的业务数据迁到 {@code target}，再删掉 {@code source}。
     *
     * <p>积分、等级、余额只取两边合并后的结果：并档是为了让顾客看到柜台给他的卡，
     * 不该顺手把他已有的积分或等级冲掉。
     */
    private void mergeInto(Member source, Member target) {
        Long from = source.getId();
        Long to = target.getId();

        mergeMapper.moveMemberCards(from, to);
        mergeMapper.moveRecharges(from, to);
        mergeMapper.moveTransactions(from, to);
        mergeMapper.moveAppointments(from, to);
        mergeMapper.moveCheckouts(from, to);
        mergeMapper.moveCommissions(from, to);
        mergeMapper.movePointsLogs(from, to);
        mergeMapper.moveOrders(from, to);
        mergeMapper.dropDuplicateNotices(from, to);
        mergeMapper.moveNotices(from, to);

        // 先删掉占位档案，手机号的唯一键才腾得出来给 target 用
        this.removeById(from);

        int points = Math.max(
                source.getPoints() == null ? 0 : source.getPoints(),
                target.getPoints() == null ? 0 : target.getPoints());
        long levelId = Math.max(
                source.getLevelId() == null ? 0L : source.getLevelId(),
                target.getLevelId() == null ? 0L : target.getLevelId());
        BigDecimal balance = (source.getBalance() == null ? BigDecimal.ZERO : source.getBalance())
                .add(target.getBalance() == null ? BigDecimal.ZERO : target.getBalance());

        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, to)
                .set(Member::getPoints, points)
                .set(Member::getLevelId, levelId)
                .set(Member::getBalance, balance)
                .setSql("version = version + 1");
        this.update(wrapper);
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
        boolean updated = this.update(wrapper);
        if (!updated) {
            log.warn("会员余额扣减失败：会员 {} 需扣 {} 元，余额不足或会员不存在",
                    memberId, amount.toPlainString());
        } else {
            log.info("会员余额扣减：会员 {} 扣减 {} 元", memberId, amount.toPlainString());
        }
        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Member updateProfile(Long memberId, String phone, Long levelId) {
        Member self = this.getById(memberId);
        if (self == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在");
        }
        if (phone != null && !phone.matches("1[3-9]\\d{9}")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "手机号格式不正确");
        }

        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId);

        if (phone != null && !phone.equals(self.getPhone())) {
            Member holder = this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getPhone, phone));
            if (holder != null && !holder.getId().equals(memberId)) {
                log.warn("修改会员资料失败：会员 {} 目标手机号 {} 已被会员 {} 占用",
                        memberId, maskPhone(phone), holder.getId());
                throw new BusinessException(ErrorCode.PHONE_EXISTS);
            }
            wrapper.set(Member::getPhone, phone);
            // 占位档案的 openid 是按旧手机号造的，改号要一起换：
            // 不换的话旧号将来分给新顾客建档时会撞 openid 唯一键
            if (self.getOpenid() != null && self.getOpenid().startsWith(STAFF_OPENID_PREFIX)) {
                wrapper.set(Member::getOpenid, STAFF_OPENID_PREFIX + phone);
            }
        }
        if (levelId != null) {
            wrapper.set(Member::getLevelId, levelId);
        }
        wrapper.setSql("version = version + 1");
        this.update(wrapper);
        Member updated = this.getById(memberId);
        log.info("会员资料修改：会员 {} 手机号 {} 等级 {}",
                memberId, maskPhone(updated.getPhone()), updated.getLevelId());
        return updated;
    }

    /** 手机号脱敏为 138****1234，避免日志里出现完整号码。 */
    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return "****";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
