package com.moxi.account.service;

import com.moxi.account.entity.MemberLevel;

import java.math.BigDecimal;
import java.util.List;

/**
 * 会员等级维护：几档、每档折扣多少、积分几倍。
 *
 * <p>等级用「累计消费门槛」自动升，只升不降——门店口径里消费过的顾客不该因为
 * 一次退款掉档。折扣只作用在订单整单，积分倍率作用在消费积分上。
 */
public interface MemberLevelService {

    /** 全部等级，按档位升序。status 传 1 只看启用中的。 */
    List<MemberLevel> list(Integer status);

    MemberLevel findById(Long id);

    /**
     * 按累计消费金额找该落哪一档：取门槛不超过金额的最高一档。
     *
     * @return 命中的等级，一档都不够时返回 null（即「普通会员」，不打折 1 倍积分）
     */
    MemberLevel matchByAmount(Long storeId, BigDecimal amount);

    /** 会员当前生效的等级；没设等级或等级已停用时返回 null。 */
    MemberLevel levelOf(Long memberId);

    /**
     * 订单折扣：按会员等级算出整单立减金额。
     * 没有会员、没有等级、等级不打折都返回 0。
     */
    BigDecimal discountFor(Long memberId, BigDecimal totalAmount);

    /** 按实付金额与会员等级算消费积分，四舍五入取整。 */
    int pointsFor(Long memberId, BigDecimal paidAmount);

    /**
     * 按累计消费金额升档：只升不降，已经比目标档高就不动。
     *
     * @return 升上去后的等级；没升档返回 null
     */
    MemberLevel upgradeIfHigher(Long memberId, BigDecimal cumulativeAmount);

    /** 新增等级档位，同店档位序号不可重复。 */
    MemberLevel create(MemberLevel level);

    /** 修改等级档位，同店档位序号不可与其他档重复。 */
    MemberLevel update(Long id, MemberLevel level);

    /** 删除等级。还有会员挂着这个等级时不允许删。 */
    void delete(Long id);

    /** 启用/停用等级（1 启用 / 0 停用）；停用后该档会员按普通会员处理。 */
    MemberLevel setStatus(Long id, Integer status);

    /** 等级概览：档数、启用数、最高折扣档名。 */
    LevelStats stats(Long storeId);

    /** 等级概览数据。 */
    class LevelStats {
        private final int total;
        private final int active;
        private final String topName;
        private final BigDecimal topDiscount;

        public LevelStats(int total, int active, String topName, BigDecimal topDiscount) {
            this.total = total;
            this.active = active;
            this.topName = topName;
            this.topDiscount = topDiscount;
        }

        public int getTotal() {
            return total;
        }

        public int getActive() {
            return active;
        }

        public String getTopName() {
            return topName;
        }

        public BigDecimal getTopDiscount() {
            return topDiscount;
        }
    }
}
