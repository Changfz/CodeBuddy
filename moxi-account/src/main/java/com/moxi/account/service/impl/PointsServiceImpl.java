package com.moxi.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.PointsLog;
import com.moxi.account.mapper.MemberPointsMapper;
import com.moxi.account.mapper.PointsLogMapper;
import com.moxi.account.service.MemberLevelService;
import com.moxi.account.service.PointsService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 会员积分：消费按等级倍率送分、人工调整及全额退款时收回原赠积分。 */
@Service
public class PointsServiceImpl extends ServiceImpl<PointsLogMapper, PointsLog>
        implements PointsService {

    private static final Logger log = LoggerFactory.getLogger(PointsServiceImpl.class);

    private static final Long DEFAULT_STORE = 1L;
    private static final String BIZ_CONSUME = "CONSUME_GAIN";
    private static final String BIZ_ADJUST = "ADJUST";

    private final MemberPointsMapper memberPointsMapper;
    private final MemberLevelService memberLevelService;

    public PointsServiceImpl(MemberPointsMapper memberPointsMapper,
                             MemberLevelService memberLevelService) {
        this.memberPointsMapper = memberPointsMapper;
        this.memberLevelService = memberLevelService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointsLog gainOnConsume(Long memberId, BigDecimal paidAmount, String bizNo,
                                   String remark, String operator) {
        if (memberId == null || memberId <= 0) {
            return null;
        }
        int gain = memberLevelService.pointsFor(memberId, paidAmount);
        if (gain <= 0) {
            return null;
        }
        PointsLog entry = write(memberId, gain, BIZ_CONSUME, bizNo, remark, operator);
        log.info("消费送积分：会员 {} 单号 {} +{} 分，积分余额 {} → {} 分，备注 {}",
                memberId, bizNo, gain, entry.getBeforePoints(), entry.getAfterPoints(), remark);
        return entry;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointsLog adjust(Long memberId, int delta, String remark, String operator) {
        if (memberId == null || memberId <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请指定会员");
        }
        if (delta == 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "调整分数不能为 0");
        }
        PointsLog entry = write(memberId, delta, BIZ_ADJUST, null, remark, operator);
        log.info("积分人工调整：会员 {} 变动 {} 分，积分余额 {} → {} 分，备注 {}，操作人 {}",
                memberId, delta, entry.getBeforePoints(), entry.getAfterPoints(), remark, operator);
        return entry;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int revokeByBizNo(Long memberId, String bizNo, String operator) {
        if (memberId == null || bizNo == null || bizNo.isBlank()) {
            return 0;
        }
        PointsLog origin = this.getOne(new LambdaQueryWrapper<PointsLog>()
                .eq(PointsLog::getMemberId, memberId)
                .eq(PointsLog::getBizType, BIZ_CONSUME)
                .eq(PointsLog::getBizNo, bizNo)
                .gt(PointsLog::getChangePoints, 0)
                .orderByDesc(PointsLog::getId)
                .last("limit 1"));
        if (origin == null) {
            return 0;
        }
        // 已经撤销过就不再扣第二次
        Long revoked = this.count(new LambdaQueryWrapper<PointsLog>()
                .eq(PointsLog::getMemberId, memberId)
                .eq(PointsLog::getBizType, BIZ_CONSUME + "_REVOKE")
                .eq(PointsLog::getBizNo, bizNo));
        if (revoked != null && revoked > 0) {
            log.warn("积分撤销跳过：会员 {} 单号 {} 已撤销过，不重复扣减", memberId, bizNo);
            return 0;
        }

        Integer before = memberPointsMapper.selectPoints(memberId);
        if (before == null) {
            log.warn("积分撤销跳过：会员 {} 不存在", memberId);
            return 0;
        }
        // 会员可能已经把积分花掉了，能扣多少扣多少，不把余额打成负数
        int want = origin.getChangePoints();
        int actual = Math.min(want, before);
        if (actual <= 0) {
            log.warn("积分撤销跳过：会员 {} 单号 {} 当前积分为 {}，无法收回原赠 {} 分",
                    memberId, bizNo, before, want);
            return 0;
        }
        int rows = memberPointsMapper.addPoints(memberId, -actual);
        if (rows == 0) {
            log.warn("积分撤销失败：会员 {} 单号 {} 积分扣减条件更新未命中", memberId, bizNo);
            return 0;
        }
        if (actual < want) {
            log.warn("积分撤销不足额：会员 {} 单号 {} 原赠 {} 分，当前积分仅够收回 {} 分",
                    memberId, bizNo, want, actual);
        }
        PointsLog entry = new PointsLog();
        entry.setStoreId(origin.getStoreId() == null ? DEFAULT_STORE : origin.getStoreId());
        entry.setMemberId(memberId);
        entry.setChangePoints(-actual);
        entry.setBeforePoints(before);
        entry.setAfterPoints(before - actual);
        entry.setBizType(BIZ_CONSUME + "_REVOKE");
        entry.setBizNo(bizNo);
        entry.setRemark("订单退款，收回消费积分");
        this.save(entry);
        log.info("退款收回积分：会员 {} 单号 {} 收回 {} 分，积分余额 {} → {} 分，操作人 {}",
                memberId, bizNo, actual, before, before - actual, operator);
        return actual;
    }

    @Override
    public List<PointsLog> listByMember(Long memberId, int limit) {
        if (memberId == null) {
            return List.of();
        }
        int size = limit <= 0 ? 50 : Math.min(limit, 200);
        return this.list(new LambdaQueryWrapper<PointsLog>()
                .eq(PointsLog::getMemberId, memberId)
                .orderByDesc(PointsLog::getId)
                .last("limit " + size));
    }

    @Override
    public int pointsOf(Long memberId) {
        if (memberId == null) {
            return 0;
        }
        Integer points = memberPointsMapper.selectPoints(memberId);
        return points == null ? 0 : points;
    }

    @Override
    public PointsStats stats(Long storeId) {
        int members = memberPointsMapper.countMembers();
        long total = memberPointsMapper.sumPoints();
        LocalDate first = LocalDate.now().withDayOfMonth(1);
        int monthGain = getBaseMapper().sumGain(
                storeId == null ? DEFAULT_STORE : storeId,
                first.atStartOfDay(),
                first.plusMonths(1).atStartOfDay());
        return new PointsStats(members, total, monthGain);
    }

    /** 统一的写流水入口：先动余额再记流水，余额条件更新失败即积分不足。 */
    private PointsLog write(Long memberId, int delta, String bizType, String bizNo,
                            String remark, String operator) {
        Integer before = memberPointsMapper.selectPoints(memberId);
        if (before == null) {
            log.warn("积分变动失败：会员 {} 不存在", memberId);
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在，id=" + memberId);
        }
        if (delta < 0 && before + delta < 0) {
            log.warn("积分不足：会员 {} 当前 {} 分，尝试扣减 {} 分", memberId, before, -delta);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "积分不足，当前 " + before + " 分，要扣 " + (-delta) + " 分");
        }
        int rows = memberPointsMapper.addPoints(memberId, delta);
        if (rows == 0) {
            log.warn("积分变动失败：会员 {} 当前 {} 分，变动 {} 分", memberId, before, delta);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "积分不足，扣减失败");
        }
        PointsLog entry = new PointsLog();
        entry.setStoreId(DEFAULT_STORE);
        entry.setMemberId(memberId);
        entry.setChangePoints(delta);
        entry.setBeforePoints(before);
        entry.setAfterPoints(before + delta);
        entry.setBizType(bizType);
        entry.setBizNo(bizNo);
        entry.setRemark(operator == null || operator.isBlank()
                ? remark : remark + "（操作人 " + operator + "）");
        this.save(entry);
        return entry;
    }
}
