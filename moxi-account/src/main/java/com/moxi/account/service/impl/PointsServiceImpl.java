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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class PointsServiceImpl extends ServiceImpl<PointsLogMapper, PointsLog>
        implements PointsService {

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
        return write(memberId, gain, BIZ_CONSUME, bizNo, remark, operator);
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
        return write(memberId, delta, BIZ_ADJUST, null, remark, operator);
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
            return 0;
        }

        Integer before = memberPointsMapper.selectPoints(memberId);
        if (before == null) {
            return 0;
        }
        // 会员可能已经把积分花掉了，能扣多少扣多少，不把余额打成负数
        int want = origin.getChangePoints();
        int actual = Math.min(want, before);
        if (actual <= 0) {
            return 0;
        }
        int rows = memberPointsMapper.addPoints(memberId, -actual);
        if (rows == 0) {
            return 0;
        }
        PointsLog log = new PointsLog();
        log.setStoreId(origin.getStoreId() == null ? DEFAULT_STORE : origin.getStoreId());
        log.setMemberId(memberId);
        log.setChangePoints(-actual);
        log.setBeforePoints(before);
        log.setAfterPoints(before - actual);
        log.setBizType(BIZ_CONSUME + "_REVOKE");
        log.setBizNo(bizNo);
        log.setRemark("订单退款，收回消费积分");
        this.save(log);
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
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在，id=" + memberId);
        }
        if (delta < 0 && before + delta < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "积分不足，当前 " + before + " 分，要扣 " + (-delta) + " 分");
        }
        int rows = memberPointsMapper.addPoints(memberId, delta);
        if (rows == 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "积分不足，扣减失败");
        }
        PointsLog log = new PointsLog();
        log.setStoreId(DEFAULT_STORE);
        log.setMemberId(memberId);
        log.setChangePoints(delta);
        log.setBeforePoints(before);
        log.setAfterPoints(before + delta);
        log.setBizType(bizType);
        log.setBizNo(bizNo);
        log.setRemark(operator == null || operator.isBlank()
                ? remark : remark + "（操作人 " + operator + "）");
        this.save(log);
        return log;
    }
}
