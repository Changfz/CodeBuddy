package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.order.dto.OrderView;
import com.moxi.order.service.OrderService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单查询：列表 + 详情 + 概览。
 *
 * <p>下单与收款仍在 {@link CashierController}，这里只负责「查」。
 * 收银台是现场操作，订单页是事后核对，两者关注点不同：
 * 前者要快，后者要能按手机号、单号、日期翻账。
 */
@RestController
@RequestMapping("/admin/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public Result<List<OrderView>> list(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        OrderView.Query q = new OrderView.Query();
        q.setOrderNo(trimToNull(orderNo));
        q.setPhone(trimToNull(phone));
        q.setStatus(status);
        q.setOrderType(trimToNull(orderType));
        // 起止按自然日闭区间：to 传 12-11 能查到当天 23:59 的单
        q.setFrom(from == null ? null : from.atStartOfDay());
        q.setTo(to == null ? null : to.plusDays(1).atStartOfDay());
        q.setLimit(limit);
        q.setOffset(offset);
        return Result.ok(orderService.listViews(q));
    }

    @GetMapping("/summary")
    public Result<OrderView.Summary> summary() {
        return Result.ok(orderService.summary());
    }

    @GetMapping("/{id}")
    public Result<OrderView> detail(@PathVariable Long id) {
        OrderView view = orderService.detail(id);
        if (view == null) {
            return Result.fail(404, "订单不存在");
        }
        return Result.ok(view);
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
