package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.InvTransaction;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.enums.InvBizType;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.InvTransactionMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.goods.service.StockService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 库存管理：查存量、看流水、盘点调整。
 *
 * <p>库存变动本身由订单与核销驱动（{@link StockService}），这里只负责
 * 「看得见」和「手工纠正」两件事。调整走的是同一个 StockService，
 * 所以流水表不会出现两套写法。
 */
@RestController
@RequestMapping("/admin/inventory")
public class InventoryController {

    private final InvStockMapper stockMapper;
    private final InvTransactionMapper transactionMapper;
    private final SkuMapper skuMapper;
    private final StockService stockService;

    public InventoryController(InvStockMapper stockMapper,
                               InvTransactionMapper transactionMapper,
                               SkuMapper skuMapper,
                               StockService stockService) {
        this.stockMapper = stockMapper;
        this.transactionMapper = transactionMapper;
        this.skuMapper = skuMapper;
        this.stockService = stockService;
    }

    /**
     * 库存总览：每个启用商品一行，带可用量、预警线与成本金额。
     *
     * <p>以 sku 表为基准 left join 库存表，而不是反过来——反过来的话
     * 从没入过库的商品会整个消失，恰恰是这种商品最需要被看见。
     */
    @GetMapping("/stocks")
    public Result<List<Map<String, Object>>> stocks(@RequestParam(defaultValue = "1") Long storeId,
                                                    @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<Sku> q = new LambdaQueryWrapper<Sku>()
                .eq(Sku::getStatus, 1)
                .eq(Sku::getDeleted, 0);
        if (keyword != null && !keyword.isBlank()) {
            q.like(Sku::getSkuName, keyword.trim());
        }
        List<Sku> skus = skuMapper.selectList(q);
        if (skus.isEmpty()) {
            return Result.ok(List.of());
        }

        Map<Long, InvStock> bySku = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                        .eq(InvStock::getStoreId, storeId)).stream()
                .collect(Collectors.toMap(InvStock::getSkuId, Function.identity(), (a, b) -> a));

        List<Map<String, Object>> data = new ArrayList<>(skus.size());
        for (Sku s : skus) {
            InvStock st = bySku.get(s.getId());
            BigDecimal qty = st == null || st.getQuantity() == null ? BigDecimal.ZERO : st.getQuantity();
            BigDecimal locked = st == null || st.getLockedQuantity() == null
                    ? BigDecimal.ZERO : st.getLockedQuantity();
            BigDecimal cost = s.getCostPrice() == null ? BigDecimal.ZERO : s.getCostPrice();
            int warn = s.getWarnStock() == null ? 0 : s.getWarnStock();

            Map<String, Object> row = new HashMap<>();
            row.put("skuId", s.getId());
            row.put("skuName", s.getSkuName());
            row.put("spec", s.getSpec());
            row.put("barcode", s.getBarcode());
            row.put("price", s.getPrice());
            row.put("costPrice", cost);
            row.put("quantity", qty);
            row.put("lockedQuantity", locked);
            // 可用 = 现有 - 已锁定；锁定是下单未出库的部分，不能让收银员重复卖
            row.put("available", qty.subtract(locked));
            row.put("warnStock", warn);
            row.put("stockValue", cost.multiply(qty));
            row.put("belowWarn", warn > 0 && qty.compareTo(BigDecimal.valueOf(warn)) <= 0);
            data.add(row);
        }
        // 低于预警线的排前面，其余按名称
        data.sort((a, b) -> {
            boolean ba = (Boolean) a.get("belowWarn");
            boolean bb = (Boolean) b.get("belowWarn");
            if (ba != bb) return ba ? -1 : 1;
            return String.valueOf(a.get("skuName")).compareTo(String.valueOf(b.get("skuName")));
        });
        return Result.ok(data);
    }

    /** 库存流水，按时间倒序。 */
    @GetMapping("/transactions")
    public Result<List<Map<String, Object>>> transactions(
            @RequestParam(defaultValue = "1") Long storeId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(defaultValue = "100") Integer limit) {

        int size = limit == null || limit <= 0 ? 100 : Math.min(limit, 500);

        LambdaQueryWrapper<InvTransaction> q = new LambdaQueryWrapper<InvTransaction>()
                .eq(InvTransaction::getStoreId, storeId);
        if (skuId != null) q.eq(InvTransaction::getSkuId, skuId);
        if (bizType != null && !bizType.isBlank()) q.eq(InvTransaction::getBizType, bizType);
        if (start != null) q.ge(InvTransaction::getCreateTime, start.atStartOfDay());
        if (end != null) q.lt(InvTransaction::getCreateTime, end.plusDays(1).atStartOfDay());
        q.orderByDesc(InvTransaction::getId).last("limit " + size);

        List<InvTransaction> rows = transactionMapper.selectList(q);
        if (rows.isEmpty()) {
            return Result.ok(List.of());
        }

        // 商品名一次批量查出，不逐条查
        List<Long> ids = rows.stream().map(InvTransaction::getSkuId).distinct().toList();
        Map<Long, String> names = skuMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Sku::getId, Sku::getSkuName, (a, b) -> a));

        List<Map<String, Object>> data = rows.stream().map(t -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", t.getId());
            m.put("skuId", t.getSkuId());
            m.put("skuName", names.getOrDefault(t.getSkuId(), "商品 " + t.getSkuId()));
            m.put("bizType", t.getBizType());
            m.put("changeQty", t.getChangeQty());
            m.put("beforeQty", t.getBeforeQty());
            m.put("afterQty", t.getAfterQty());
            m.put("bizNo", t.getBizNo());
            m.put("operator", t.getOperator());
            m.put("remark", t.getRemark());
            m.put("createTime", t.getCreateTime());
            return m;
        }).toList();
        return Result.ok(data);
    }

    /**
     * 盘点调整：把库存改成目标值，差额写一条 STOCKTAKE 流水。
     *
     * <p>不直接 update 库存表——那样流水对不上账，事后查不出谁改的。
     */
    @PostMapping("/stocks/{skuId}/adjust")
    public Result<Map<String, Object>> adjust(@PathVariable Long skuId,
                                              @RequestParam(defaultValue = "1") Long storeId,
                                              @RequestParam BigDecimal targetQuantity,
                                              @RequestParam(required = false) String remark,
                                              Authentication authentication) {
        if (targetQuantity == null || targetQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "盘点数量不能为负");
        }
        BigDecimal before = stockService.availableQuantity(storeId, skuId);
        BigDecimal diff = targetQuantity.subtract(before);

        Map<String, Object> out = new HashMap<>();
        out.put("before", before);
        out.put("target", targetQuantity);
        out.put("diff", diff);
        if (diff.compareTo(BigDecimal.ZERO) == 0) {
            out.put("changed", false);
            return Result.ok(out);
        }

        String op = authentication == null ? "system" : authentication.getName();
        String note = remark == null || remark.isBlank() ? "盘点调整" : remark.trim();
        if (diff.compareTo(BigDecimal.ZERO) > 0) {
            stockService.increase(storeId, skuId, diff, "STOCKTAKE", null, op, note);
        } else {
            // 盘亏时扣的是绝对值；库存不够扣（账面本就没有）会抛「库存不足」，
            // 这种情况说明账面数据已经错了，需要人工核对而不是硬改
            stockService.deduct(storeId, skuId, diff.negate(), "STOCKTAKE", null, op, note);
        }
        out.put("changed", true);
        out.put("quantity", stockService.availableQuantity(storeId, skuId));
        return Result.ok(out);
    }

    /**
     * 采购入库：一次提交多行商品，生成一个采购单号。
     *
     * <p>控制器方法上开事务：StockService.increase 每条自己有事务，但一张采购单
     * 中途某行失败时，前面已经加进去的库存不能留着，否则账上多出一堆无来源库存。
     */
    @PostMapping("/purchase")
    @Transactional(rollbackFor = Exception.class)
    public Result<Map<String, Object>> purchase(@RequestBody Map<String, Object> body,
                                                Authentication authentication) {
        Long storeId = longVal(body.get("storeId"), 1L);
        Object rawItems = body.get("items");
        if (!(rawItems instanceof List<?> items) || items.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请至少填写一行采购商品");
        }
        String remark = strVal(body.get("remark"));
        String note = remark == null ? "采购入库" : remark;
        String operator = authentication == null ? "system" : authentication.getName();
        String bizNo = "PO" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"));

        BigDecimal totalQuantity = BigDecimal.ZERO;
        int lines = 0;
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> raw)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "采购明细格式不对");
            }
            Long skuId = longVal(raw.get("skuId"), null);
            if (skuId == null) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "采购明细缺少商品");
            }
            BigDecimal quantity = decVal(raw.get("quantity"));
            if (quantity == null || quantity.signum() <= 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "采购数量必须大于 0");
            }
            Sku sku = skuMapper.selectById(skuId);
            if (sku == null || Integer.valueOf(1).equals(sku.getDeleted())) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "商品不存在，id=" + skuId);
            }
            stockService.increase(storeId, skuId, quantity,
                    InvBizType.PURCHASE_IN.name(), bizNo, operator, note);
            totalQuantity = totalQuantity.add(quantity);
            lines++;
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bizNo", bizNo);
        data.put("lines", lines);
        data.put("totalQuantity", totalQuantity);
        return Result.ok(data);
    }

    /** 某商品最近若干条流水，用于在库存表里展开查看。 */
    @GetMapping("/stocks/{skuId}/transactions")
    public Result<List<Map<String, Object>>> skuTransactions(@PathVariable Long skuId,
                                                             @RequestParam(defaultValue = "1") Long storeId,
                                                             @RequestParam(defaultValue = "20") Integer limit) {
        return transactions(storeId, skuId, null, null, null, limit);
    }

    /* ===================== 内部 ===================== */

    private static String strVal(Object v) {
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static Long longVal(Object v, Long def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return Long.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数字格式不对：" + v);
        }
    }

    private static BigDecimal decVal(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数量格式不对：" + v);
        }
    }
}
