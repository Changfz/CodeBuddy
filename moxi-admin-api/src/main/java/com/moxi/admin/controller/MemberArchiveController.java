package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.MemberLevel;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.mapper.MemberLevelMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.Card;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 会员档案：一人一档，含持卡、账户流水、可开卡项。
 *
 * <p>与 {@link MemberController} 分开是因为那个只管「找人」——
 * 收银台开单前要轻量、要快；这里是管理页面用，一次取齐一个会员的全部信息。
 */
@RestController
@RequestMapping("/admin/member-archive")
public class MemberArchiveController {

    private final MemberMapper memberMapper;
    private final MemberCardService memberCardService;
    private final AccTransactionMapper accTransactionMapper;
    private final MemberLevelMapper levelMapper;
    private final CardMapper cardMapper;

    public MemberArchiveController(MemberMapper memberMapper,
                                   MemberCardService memberCardService,
                                   AccTransactionMapper accTransactionMapper,
                                   MemberLevelMapper levelMapper,
                                   CardMapper cardMapper) {
        this.memberMapper = memberMapper;
        this.memberCardService = memberCardService;
        this.accTransactionMapper = accTransactionMapper;
        this.levelMapper = levelMapper;
        this.cardMapper = cardMapper;
    }

    /** 会员档案详情：基本信息 + 等级名 + 持卡概览。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        Member m = memberMapper.selectById(id);
        if (m == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员不存在，id=" + id);
        }

        Map<Long, MemberLevel> levels = levelMapper.selectList(null).stream()
                .collect(Collectors.toMap(MemberLevel::getId, l -> l, (a, b) -> a));
        MemberLevel level = levels.get(m.getLevelId());

        List<MemberCard> cards = memberCardService.listByMember(id, null);
        int activeCards = 0;
        int totalRemainTimes = 0;
        java.math.BigDecimal cardBalance = java.math.BigDecimal.ZERO;
        for (MemberCard c : cards) {
            boolean active = c.getStatus() != null && c.getStatus() == 1;
            if (active) {
                activeCards++;
                // 只算生效卡的次数：过期卡上的次数用不了，算进来会让店员以为顾客还能来
                totalRemainTimes += c.getRemainingTimes() == null ? 0 : c.getRemainingTimes();
            }
            // 余额不按卡状态过滤：储值卡即使过期，里面的钱仍是顾客的，
            // 从「卡内余额」里扣掉等于让这笔钱凭空消失，柜台上会对不上账
            cardBalance = cardBalance.add(
                    c.getBalance() == null ? java.math.BigDecimal.ZERO : c.getBalance());
        }

        Map<String, Object> out = new HashMap<>();
        out.put("id", m.getId());
        out.put("phone", m.getPhone());
        out.put("openid", m.getOpenid());
        out.put("levelId", m.getLevelId());
        out.put("levelName", level == null || level.getName() == null ? "普通会员" : level.getName());
        out.put("discountRate", level == null || level.getDiscountRate() == null
                ? java.math.BigDecimal.ONE : level.getDiscountRate());
        out.put("createTime", m.getCreateTime());
        out.put("points", m.getPoints());
        out.put("balance", m.getBalance());
        out.put("inviteBy", m.getInviteBy());
        out.put("cardCount", cards.size());
        out.put("activeCards", activeCards);
        out.put("remainTimes", totalRemainTimes);
        out.put("cardBalance", cardBalance);
        return Result.ok(out);
    }

    /** 持卡明细。 */
    @GetMapping("/{id}/cards")
    public Result<List<MemberCard>> cards(@PathVariable Long id,
                                          @RequestParam(required = false) Integer status) {
        return Result.ok(memberCardService.listByMember(id, status));
    }

    /** 账户流水：扣次、充值、余额消费、退款全在这张表。 */
    @GetMapping("/{id}/transactions")
    public Result<List<Map<String, Object>>> transactions(@PathVariable Long id,
                                                          @RequestParam(defaultValue = "50") Integer limit) {
        int size = limit == null || limit <= 0 ? 50 : Math.min(limit, 200);

        List<AccTransaction> rows = accTransactionMapper.selectList(
                new LambdaQueryWrapper<AccTransaction>()
                        .eq(AccTransaction::getMemberId, id)
                        .orderByDesc(AccTransaction::getId)
                        .last("limit " + size));
        if (rows.isEmpty()) {
            return Result.ok(List.of());
        }

        // 卡名一次查出，不逐条查
        List<Long> cardIds = rows.stream().map(AccTransaction::getMemberCardId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> cardNames = cardIds.isEmpty() ? Map.of()
                : memberCardService.listByMember(id, null).stream()
                .filter(c -> cardIds.contains(c.getId()))
                .collect(Collectors.toMap(MemberCard::getId, MemberCard::getCardName, (a, b) -> a));

        List<Map<String, Object>> data = new ArrayList<>(rows.size());
        for (AccTransaction t : rows) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", t.getId());
            m.put("bizType", t.getBizType());
            m.put("cardName", t.getMemberCardId() == null ? null
                    : cardNames.getOrDefault(t.getMemberCardId(), "卡 " + t.getMemberCardId()));
            m.put("changeTimes", t.getChangeTimes());
            m.put("changeAmount", t.getChangeAmount());
            m.put("beforeTimes", t.getBeforeTimes());
            m.put("afterTimes", t.getAfterTimes());
            m.put("beforeAmount", t.getBeforeAmount());
            m.put("afterAmount", t.getAfterAmount());
            m.put("bizNo", t.getBizNo());
            m.put("operator", t.getOperator());
            m.put("remark", t.getRemark());
            m.put("createTime", t.getCreateTime());
            data.add(m);
        }
        return Result.ok(data);
    }

    /** 会员等级清单，页面下拉用。 */
    @GetMapping("/levels")
    public Result<List<MemberLevel>> levels() {
        return Result.ok(levelMapper.selectList(
                new LambdaQueryWrapper<MemberLevel>().orderByAsc(MemberLevel::getLevelNo)));
    }

    /** 可开卡项（在售），开卡对话框用。 */
    @GetMapping("/openable-cards")
    public Result<List<Card>> openableCards() {
        return Result.ok(cardMapper.selectList(new LambdaQueryWrapper<Card>()
                .eq(Card::getStatus, 1)
                .eq(Card::getDeleted, 0)
                .orderByAsc(Card::getSortNo)));
    }
}
