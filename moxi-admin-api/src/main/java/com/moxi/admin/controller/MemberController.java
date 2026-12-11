package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    public MemberController(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    /**
     * 按手机号后几位或会员 ID 找人。
     * 没给关键字时返回最近建档的几位，方便收银员直接点选。
     */
    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "20") Integer limit) {
        int size = limit == null || limit <= 0 ? 20 : Math.min(limit, 50);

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
        query.orderByDesc(Member::getId).last("limit " + size);

        List<Map<String, Object>> data = memberMapper.selectList(query).stream().map(m -> {
            Map<String, Object> row = new HashMap<>();
            row.put("id", m.getId());
            row.put("phone", m.getPhone());
            row.put("levelId", m.getLevelId());
            row.put("points", m.getPoints());
            row.put("balance", m.getBalance());
            row.put("createTime", m.getCreateTime());
            return row;
        }).toList();
        return Result.ok(data);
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
