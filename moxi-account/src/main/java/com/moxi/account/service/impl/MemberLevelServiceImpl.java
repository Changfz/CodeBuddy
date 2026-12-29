package com.moxi.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.MemberLevel;
import com.moxi.account.mapper.MemberLevelMapper;
import com.moxi.account.mapper.MemberPointsMapper;
import com.moxi.account.service.MemberLevelService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** 会员等级：折扣与积分倍率计算、按累计消费自动升级（只升不降）及档位维护。 */
@Service
public class MemberLevelServiceImpl extends ServiceImpl<MemberLevelMapper, MemberLevel>
        implements MemberLevelService {

    private static final Logger log = LoggerFactory.getLogger(MemberLevelServiceImpl.class);

    private static final Long DEFAULT_STORE = 1L;
    private static final BigDecimal NO_DISCOUNT = new BigDecimal("1.00");
    private static final BigDecimal DEFAULT_RATE = BigDecimal.ONE;

    private final MemberPointsMapper memberPointsMapper;

    public MemberLevelServiceImpl(MemberPointsMapper memberPointsMapper) {
        this.memberPointsMapper = memberPointsMapper;
    }

    @Override
    public List<MemberLevel> list(Integer status) {
        LambdaQueryWrapper<MemberLevel> q = new LambdaQueryWrapper<>();
        if (status != null) {
            q.eq(MemberLevel::getStatus, status);
        }
        return this.list(q.orderByAsc(MemberLevel::getLevelNo));
    }

    @Override
    public MemberLevel findById(Long id) {
        if (id == null) {
            return null;
        }
        return this.getById(id);
    }

    @Override
    public MemberLevel matchByAmount(Long storeId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            return null;
        }
        Long store = storeId == null ? DEFAULT_STORE : storeId;
        // 门槛不超过消费金额的最高一档：门槛降序取第一条
        return this.getOne(new LambdaQueryWrapper<MemberLevel>()
                .eq(MemberLevel::getStoreId, store)
                .eq(MemberLevel::getStatus, 1)
                .le(MemberLevel::getUpgradeAmount, amount)
                .orderByDesc(MemberLevel::getUpgradeAmount)
                .last("limit 1"));
    }

    @Override
    public MemberLevel levelOf(Long memberId) {
        if (memberId == null) {
            return null;
        }
        Long levelId = memberPointsMapper.selectLevelId(memberId);
        if (levelId == null || levelId <= 0) {
            return null;
        }
        MemberLevel level = this.getById(levelId);
        // 等级停用后，挂在它上面的会员按普通会员对待，不按旧折扣继续打折
        if (level == null || level.getStatus() == null || level.getStatus() != 1) {
            return null;
        }
        return level;
    }

    @Override
    public BigDecimal discountFor(Long memberId, BigDecimal totalAmount) {
        if (memberId == null || totalAmount == null
                || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        MemberLevel level = levelOf(memberId);
        if (level == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal rate = level.getDiscountRate() == null ? NO_DISCOUNT : level.getDiscountRate();
        if (rate.compareTo(NO_DISCOUNT) >= 0 || rate.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        // 立减 = 原价 × (1 - 折扣率)，四舍五入到分
        BigDecimal off = totalAmount.multiply(BigDecimal.ONE.subtract(rate))
                .setScale(2, RoundingMode.HALF_UP);
        return off.min(totalAmount);
    }

    @Override
    public int pointsFor(Long memberId, BigDecimal paidAmount) {
        if (paidAmount == null || paidAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        BigDecimal rate = DEFAULT_RATE;
        MemberLevel level = levelOf(memberId);
        if (level != null && level.getPointsRate() != null) {
            rate = level.getPointsRate();
        }
        // 1 元 1 分再乘倍率；不足 1 分抹掉，不四舍五入多送
        return paidAmount.multiply(rate).setScale(0, RoundingMode.DOWN).intValue();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberLevel upgradeIfHigher(Long memberId, BigDecimal cumulativeAmount) {
        if (memberId == null || memberId <= 0 || cumulativeAmount == null
                || cumulativeAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        MemberLevel target = matchByAmount(null, cumulativeAmount);
        if (target == null) {
            return null;
        }
        MemberLevel current = levelOf(memberId);
        // 只升不降：已在高档就不动，避免退款把人打回低档
        if (current != null && current.getLevelNo() != null && target.getLevelNo() != null
                && current.getLevelNo() >= target.getLevelNo()) {
            return null;
        }
        memberPointsMapper.setLevel(memberId, target.getId());
        log.info("会员等级升级：会员 {} 由 {} 升至 {}（累计消费 {} 元）",
                memberId, current == null ? "普通会员" : current.getName(),
                target.getName(), cumulativeAmount.toPlainString());
        return target;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberLevel create(MemberLevel level) {
        validate(level);
        Long store = level.getStoreId() == null ? DEFAULT_STORE : level.getStoreId();
        level.setStoreId(store);

        Long dup = this.count(new LambdaQueryWrapper<MemberLevel>()
                .eq(MemberLevel::getStoreId, store)
                .eq(MemberLevel::getLevelNo, level.getLevelNo()));
        if (dup != null && dup > 0) {
            log.warn("新增会员等级失败：门店 {} 第 {} 档已存在", store, level.getLevelNo());
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "第 " + level.getLevelNo() + " 档已存在，请换一个档位序号或直接修改那一档");
        }

        if (level.getStatus() == null) {
            level.setStatus(1);
        }
        if (level.getDiscountRate() == null) {
            level.setDiscountRate(NO_DISCOUNT);
        }
        if (level.getPointsRate() == null) {
            level.setPointsRate(DEFAULT_RATE);
        }
        if (level.getUpgradeAmount() == null) {
            level.setUpgradeAmount(BigDecimal.ZERO);
        }
        this.save(level);
        log.info("会员等级新增：id={} 名称 {} 档位 {} 门槛 {} 元 折扣 {} 积分倍率 {}",
                level.getId(), level.getName(), level.getLevelNo(),
                level.getUpgradeAmount().toPlainString(),
                level.getDiscountRate().toPlainString(), level.getPointsRate().toPlainString());
        return level;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberLevel update(Long id, MemberLevel level) {
        MemberLevel exist = requireLevel(id);
        validate(level);

        Long dup = this.count(new LambdaQueryWrapper<MemberLevel>()
                .eq(MemberLevel::getStoreId, exist.getStoreId())
                .eq(MemberLevel::getLevelNo, level.getLevelNo())
                .ne(MemberLevel::getId, id));
        if (dup != null && dup > 0) {
            log.warn("修改会员等级失败：门店 {} 第 {} 档已存在，等级 id={}",
                    exist.getStoreId(), level.getLevelNo(), id);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "第 " + level.getLevelNo() + " 档已存在，请换一个档位序号");
        }

        exist.setName(level.getName().trim());
        exist.setLevelNo(level.getLevelNo());
        exist.setUpgradeAmount(level.getUpgradeAmount() == null
                ? BigDecimal.ZERO : level.getUpgradeAmount());
        exist.setDiscountRate(level.getDiscountRate() == null
                ? NO_DISCOUNT : level.getDiscountRate());
        exist.setPointsRate(level.getPointsRate() == null
                ? DEFAULT_RATE : level.getPointsRate());
        if (level.getStatus() != null) {
            exist.setStatus(level.getStatus());
        }
        this.updateById(exist);
        log.info("会员等级修改：id={} 名称 {} 档位 {} 门槛 {} 元 折扣 {} 积分倍率 {}",
                id, exist.getName(), exist.getLevelNo(),
                exist.getUpgradeAmount().toPlainString(),
                exist.getDiscountRate().toPlainString(), exist.getPointsRate().toPlainString());
        return exist;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        MemberLevel level = requireLevel(id);
        int used = memberPointsMapper.countByLevel(id);
        if (used > 0) {
            log.warn("删除会员等级失败：id={} 仍有 {} 位会员在该档", id, used);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "还有 " + used + " 位会员在这一档，先把他们调到别的等级再删");
        }
        this.removeById(id);
        log.info("会员等级删除：id={} 名称 {} 档位 {}", id, level.getName(), level.getLevelNo());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberLevel setStatus(Long id, Integer status) {
        MemberLevel level = requireLevel(id);
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "状态只能是 0 停用或 1 启用");
        }
        level.setStatus(status);
        this.updateById(level);
        log.info("会员等级状态变更：id={} 名称 {} 状态 {}（0 停用 / 1 启用）",
                id, level.getName(), status);
        return level;
    }

    @Override
    public LevelStats stats(Long storeId) {
        List<MemberLevel> all = this.list((Integer) null);
        int active = 0;
        MemberLevel top = null;
        for (MemberLevel l : all) {
            if (l.getStatus() == null || l.getStatus() != 1) {
                continue;
            }
            active++;
            BigDecimal rate = l.getDiscountRate() == null ? NO_DISCOUNT : l.getDiscountRate();
            if (rate.compareTo(BigDecimal.ZERO) > 0 && rate.compareTo(NO_DISCOUNT) < 0) {
                if (top == null || rate.compareTo(top.getDiscountRate()) < 0) {
                    top = l;
                }
            }
        }
        return new LevelStats(all.size(), active,
                top == null ? null : top.getName(),
                top == null ? NO_DISCOUNT : top.getDiscountRate());
    }

    private MemberLevel requireLevel(Long id) {
        MemberLevel level = findById(id);
        if (level == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员等级不存在，id=" + id);
        }
        return level;
    }

    private void validate(MemberLevel level) {
        if (level.getName() == null || level.getName().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "等级名称不能为空");
        }
        if (level.getLevelNo() == null || level.getLevelNo() <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "档位序号必须是大于 0 的整数");
        }
        if (level.getUpgradeAmount() != null
                && level.getUpgradeAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "升级门槛不能小于 0");
        }
        BigDecimal rate = level.getDiscountRate();
        if (rate != null && (rate.compareTo(BigDecimal.ZERO) <= 0
                || rate.compareTo(BigDecimal.ONE) > 0)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "折扣率必须在 0 到 1 之间，1 为不打折");
        }
        BigDecimal pointsRate = level.getPointsRate();
        if (pointsRate != null && pointsRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "积分倍率不能小于 0");
        }
    }
}
