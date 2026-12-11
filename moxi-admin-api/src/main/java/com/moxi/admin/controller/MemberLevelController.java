package com.moxi.admin.controller;

import com.moxi.account.entity.MemberLevel;
import com.moxi.account.service.MemberLevelService;
import com.moxi.common.Result;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会员等级维护：档位、折扣、积分倍率。
 *
 * <p>等级按累计消费门槛自动升，只升不降。折扣作用在整单，积分倍率作用在消费送分。
 */
@RestController
@RequestMapping("/admin")
public class MemberLevelController {

    private final MemberLevelService memberLevelService;

    public MemberLevelController(MemberLevelService memberLevelService) {
        this.memberLevelService = memberLevelService;
    }

    /** 等级列表，按档位升序。status 传 1 只看启用中的。 */
    @GetMapping("/member-levels")
    public Result<List<MemberLevel>> list(@RequestParam(required = false) Integer status) {
        return Result.ok(memberLevelService.list(status));
    }

    /** 概览：档数 / 启用数 / 最高折扣档。 */
    @GetMapping("/member-levels/stats")
    public Result<Map<String, Object>> stats() {
        MemberLevelService.LevelStats s = memberLevelService.stats(null);
        Map<String, Object> out = new HashMap<>();
        out.put("total", s.getTotal());
        out.put("active", s.getActive());
        out.put("topName", s.getTopName());
        out.put("topDiscount", s.getTopDiscount());
        return Result.ok(out);
    }

    /**
     * 试算：给消费金额看落哪一档、打几折。
     * 收银台改价前先问一下，避免顾客问「我这单能便宜多少」答不上来。
     */
    @GetMapping("/member-levels/match")
    public Result<Map<String, Object>> match(@RequestParam java.math.BigDecimal amount) {
        MemberLevel level = memberLevelService.matchByAmount(null, amount);
        Map<String, Object> out = new HashMap<>();
        out.put("matched", level != null);
        out.put("levelId", level == null ? null : level.getId());
        out.put("levelName", level == null ? "普通会员" : level.getName());
        out.put("discountRate", level == null
                ? java.math.BigDecimal.ONE : level.getDiscountRate());
        return Result.ok(out);
    }

    /** 会员当前等级，没有则返回 matched=false。 */
    @GetMapping("/member-levels/of/{memberId}")
    public Result<Map<String, Object>> ofMember(@PathVariable Long memberId) {
        MemberLevel level = memberLevelService.levelOf(memberId);
        Map<String, Object> out = new HashMap<>();
        out.put("matched", level != null);
        out.put("levelId", level == null ? null : level.getId());
        out.put("levelName", level == null ? "普通会员" : level.getName());
        out.put("discountRate", level == null
                ? java.math.BigDecimal.ONE : level.getDiscountRate());
        out.put("pointsRate", level == null
                ? java.math.BigDecimal.ONE : level.getPointsRate());
        return Result.ok(out);
    }

    @PostMapping("/member-levels")
    public Result<MemberLevel> create(@RequestBody MemberLevel level) {
        level.setId(null);
        return Result.ok(memberLevelService.create(level));
    }

    @PutMapping("/member-levels/{id}")
    public Result<MemberLevel> update(@PathVariable Long id, @RequestBody MemberLevel level) {
        return Result.ok(memberLevelService.update(id, level));
    }

    @DeleteMapping("/member-levels/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        memberLevelService.delete(id);
        return Result.ok(null);
    }

    /** 启停。停用后这一档的会员按普通会员对待。 */
    @PutMapping("/member-levels/{id}/status")
    public Result<MemberLevel> setStatus(@PathVariable Long id,
                                         @RequestParam Integer status) {
        return Result.ok(memberLevelService.setStatus(id, status));
    }
}
