package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.account.service.PointsService;
import com.moxi.admin.dto.MemberCreateRequest;
import com.moxi.admin.dto.MemberUpdateRequest;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.dto.MemberPageRow;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.MemberService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 会员检索：收银台开单前要先认人。
 *
 * <p>之前只有按 id 查单个会员，收银员无法「输手机号找人」，
 * 而卡项订单必须挂在会员名下（开卡要 memberId），所以这条查询是收银链路的前提。
 */
@RestController
@RequestMapping("/admin/members")
public class MemberController {

    private final MemberMapper memberMapper;
    private final MemberCardMapper memberCardMapper;
    private final MemberService memberService;
    private final PointsService pointsService;

    public MemberController(MemberMapper memberMapper,
                            MemberCardMapper memberCardMapper,
                            MemberService memberService,
                            PointsService pointsService) {
        this.memberMapper = memberMapper;
        this.memberCardMapper = memberCardMapper;
        this.memberService = memberService;
        this.pointsService = pointsService;
    }

    /**
     * 店员替顾客建档。
     *
     * <p>以前会员只能靠小程序扫码自动建，顾客不扫码就没档案，开卡和收银都挂不上。
     * 顾客站在柜台前报个手机号就能先建，之后扫码登录会按手机号认回同一份档案。
     */
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody MemberCreateRequest body) {
        Member created = memberService.createByStaff(body.getPhone(), body.getLevelId());
        Map<String, Object> row = new HashMap<>();
        row.put("id", created.getId());
        row.put("phone", created.getPhone());
        row.put("levelId", created.getLevelId());
        return Result.ok(row);
    }

    /**
     * 修改会员档案。
     *
     * <p>手机号能改是必须的：顾客换号、或者前台建档时录错一位，不改这份档案就
     * 永远挂着一个打不通的号，下次按手机号找人还找不着。
     *
     * <p>等级能手动改：自动升级只看消费累计，门店给老顾客送个等级、
     * 或者顾客要求降档时得有人工入口。
     */
    @PutMapping("/{id}")
    public Result<Map<String, Object>> update(@PathVariable Long id,
                                              @RequestBody MemberUpdateRequest body) {
        Member updated = memberService.updateProfile(id, body.getPhone(), body.getLevelId());
        Map<String, Object> row = new HashMap<>();
        row.put("id", updated.getId());
        row.put("phone", updated.getPhone());
        row.put("levelId", updated.getLevelId());
        return Result.ok(row);
    }

    /**
     * 会员概览：总数 / 积分总量 / 储值余额合计。
     *
     * <p>这三个数必须由数据库汇总。页面原先是把列表返回的那 20 条加起来，
     * 会员一超过一页，「会员总数」「积分合计」「卡内余额合计」就全都不对了，
     * 而且错得没有任何提示——看着像真数。
     */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        PointsService.PointsStats s = pointsService.stats(null);
        BigDecimal balance = memberCardMapper.sumStoredBalance();

        Map<String, Object> out = new HashMap<>();
        out.put("memberCount", s.getMemberCount());
        out.put("totalPoints", s.getTotalPoints());
        out.put("totalBalance", balance == null ? BigDecimal.ZERO : balance);
        Long todayNew = memberMapper.selectCount(new LambdaQueryWrapper<Member>()
                .ge(Member::getCreateTime, LocalDate.now().atStartOfDay()));
        out.put("todayNew", todayNew == null ? 0L : todayNew);
        out.put("balanceHolders", memberCardMapper.countStoredHolders());
        return Result.ok(out);
    }

    /**
     * 会员管理页分页列表：关键字 / 等级筛选，按最新建档、卡余额或积分排序。
     *
     * <p>与旧 {@code GET /admin/members} 分开，旧接口给收银台找人用，
     * 行为（固定 20 条、只回 7 字段的 List）保持不变。
     */
    @GetMapping("/page")
    public Result<Map<String, Object>> page(@RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Long levelId,
                                            @RequestParam(defaultValue = "new") String order,
                                            @RequestParam(defaultValue = "1") Integer page,
                                            @RequestParam(defaultValue = "7") Integer pageSize) {
        int current = page == null || page < 1 ? 1 : page;
        int size = pageSize == null || pageSize <= 0 ? 7 : Math.min(pageSize, 50);
        String ord = "balance".equals(order) || "points".equals(order) ? order : "new";

        Long totalRow = memberMapper.selectCount(filter(keyword, levelId));
        long total = totalRow == null ? 0 : totalRow;
        Map<String, Object> out = new HashMap<>();
        out.put("total", total);
        if (total == 0) {
            out.put("rows", List.of());
            return Result.ok(out);
        }

        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Long asId = kw == null ? null : parseId(kw);
        List<MemberPageRow> rows = memberMapper.selectPageRows(
                kw, asId, levelId, ord, (current - 1) * size, size);
        out.put("rows", rows == null ? List.of() : rows);
        return Result.ok(out);
    }

    /**
     * 按手机号后几位或会员 ID 找人。
     * 没给关键字时返回最近建档的几位，方便收银员直接点选。
     */
    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "20") Integer limit,
                                                  @RequestParam(defaultValue = "0") Integer offset) {
        int size = limit == null || limit <= 0 ? 20 : Math.min(limit, 50);
        int skip = offset == null || offset < 0 ? 0 : offset;

        LambdaQueryWrapper<Member> query = filter(keyword, null);
        // 一页 20 条，但会员总数远不止 20：不带 offset 的话第 21 个人永远看不到
        query.orderByDesc(Member::getId).last("limit " + skip + ", " + size);

        List<Member> members = memberMapper.selectList(query);
        Map<Long, BigDecimal> cardBalance = sumCardBalance(members);

        List<Map<String, Object>> data = members.stream().map(m -> {
            Map<String, Object> row = new HashMap<>();
            row.put("id", m.getId());
            row.put("phone", m.getPhone());
            row.put("levelId", m.getLevelId());
            row.put("points", m.getPoints());
            row.put("balance", m.getBalance());
            // 钱实际躺在储值卡上，mbr_member.balance 从来没被写过。
            // 页面要显示的是「这人卡里还有多少钱」，所以另外给一个 cardBalance。
            row.put("cardBalance", cardBalance.getOrDefault(m.getId(), BigDecimal.ZERO));
            row.put("createTime", m.getCreateTime());
            return row;
        }).toList();
        return Result.ok(data);
    }

    /** 关键字（手机号片段或会员 ID）+ 等级筛选。 */
    private LambdaQueryWrapper<Member> filter(String keyword, Long levelId) {
        LambdaQueryWrapper<Member> query = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            Long asId = parseId(kw);
            if (asId != null) {
                // 纯数字既可能是手机号片段，也可能是会员 ID
                query.and(w -> w.like(Member::getPhone, kw).or().eq(Member::getId, asId));
            } else {
                query.like(Member::getPhone, kw);
            }
        }
        if (levelId != null) {
            query.eq(Member::getLevelId, levelId);
        }
        return query;
    }

    /**
     * 一次查出这批会员的储值卡余额合计，避免逐个会员查卡（N+1）。
     * 只算生效状态且是储值卡的那部分——次卡的 balance 字段没有意义。
     */
    private Map<Long, BigDecimal> sumCardBalance(List<Member> members) {
        if (members.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = members.stream().map(Member::getId).toList();
        List<MemberCard> cards = memberCardMapper.selectList(new LambdaQueryWrapper<MemberCard>()
                .in(MemberCard::getMemberId, ids)
                .eq(MemberCard::getCardType, "STORED")
                .eq(MemberCard::getStatus, 1));
        return cards.stream().collect(Collectors.toMap(
                MemberCard::getMemberId,
                c -> c.getBalance() == null ? BigDecimal.ZERO : c.getBalance(),
                BigDecimal::add));
    }

    /**
     * 纯数字关键字可能是手机号片段，也可能是会员 ID。
     * 只有落在 Long 范围内才当 ID 查，否则整串按手机号模糊匹配——
     * 直接 {@code Long.parseLong} 遇到 19 个 9 会抛 NumberFormatException，
     * 收银员敲错一位就变成 500。
     */
    private static Long parseId(String kw) {
        if (!kw.matches("\\d{1,19}")) {
            return null;
        }
        try {
            return Long.parseLong(kw);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
