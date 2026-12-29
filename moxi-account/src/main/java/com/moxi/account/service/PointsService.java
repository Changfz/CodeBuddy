package com.moxi.account.service;

import com.moxi.account.entity.PointsLog;

import java.math.BigDecimal;
import java.util.List;

/**
 * 会员积分：消费送分、人工调整、流水查询。
 *
 * <p>积分口径：按实付金额 1 元 1 分，再乘会员等级的积分倍率。
 * 全额退款时把这一单送的积分扣回来（按订单号找到原来的赠送记录），
 * 部分退款不动积分——退款金额往往不够一分的量级，来回加减只会让流水更乱。
 */
public interface PointsService {

    /** 消费送积分，倍率取会员当前等级。返回流水，金额不够一分时返回 null 且不写流水。 */
    PointsLog gainOnConsume(Long memberId, BigDecimal paidAmount, String bizNo,
                            String remark, String operator);

    /** 人工调整：正数加、负数减。扣成负数会被拒绝。 */
    PointsLog adjust(Long memberId, int delta, String remark, String operator);

    /** 撤销某一单赠送的积分（全额退款时用），返回实际扣回的分数。 */
    int revokeByBizNo(Long memberId, String bizNo, String operator);

    /** 会员积分流水，倒序。 */
    List<PointsLog> listByMember(Long memberId, int limit);

    /** 会员当前积分。 */
    int pointsOf(Long memberId);

    /** 积分概览：会员数、积分总量、本月发放。 */
    PointsStats stats(Long storeId);

    /** 积分概览数据。 */
    class PointsStats {
        private final int memberCount;
        private final long totalPoints;
        private final int monthGain;

        public PointsStats(int memberCount, long totalPoints, int monthGain) {
            this.memberCount = memberCount;
            this.totalPoints = totalPoints;
            this.monthGain = monthGain;
        }

        public int getMemberCount() {
            return memberCount;
        }

        public long getTotalPoints() {
            return totalPoints;
        }

        public int getMonthGain() {
            return monthGain;
        }
    }
}
