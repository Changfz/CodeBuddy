package com.moxi.order.service;

import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.dto.OrderView;
import com.moxi.order.entity.Order;

import java.math.BigDecimal;
import java.util.List;

/** 订单服务：下单、支付推进、取消退款与查询。 */
public interface OrderService {

    /**
     * 收银下单：计算金额、落订单与明细，状态为待支付。
     * 项目/卡项/商品的价格以服务端为准，只有收银员显式改价才采用请求价格。
     */
    Order createOrder(CreateOrderRequest request);

    /** 按订单号查询未删除订单。 */
    Order findByNo(String orderNo);

    /** 按主键查询未删除订单。 */
    Order findById(Long id);

    /**
     * 标记订单已支付。幂等：重复调用不会重复推进状态。
     *
     * @return true 表示本次真正完成了状态流转
     */
    boolean markPaid(Long orderId, BigDecimal paidAmount, String payType);

    /** 取消待支付订单。 */
    boolean cancel(Long orderId);

    /** 退款：累加退款金额，全额退完则状态置为已退款。 */
    Order refund(Long orderId, BigDecimal amount, String remark);

    /**
     * 订单列表：带会员手机号，支持单号模糊、手机号精确、状态、类型、日期区间。
     * 只返回订单主体，不带明细——列表要的是「哪一单、多少钱、什么状态」。
     */
    List<OrderView> listViews(OrderView.Query query);

    /** 订单详情：带明细，供收银小票与核对。订单不存在时返回 null。 */
    OrderView detail(Long orderId);

    /**
     * 某个会员自己的订单，倒序（小程序「我的订单」）。
     *
     * <p>按 {@code member_id} 取而不是按手机号：柜台建档还没绑号的会员
     * 手机号是空的，按号查会一条都查不出来。
     */
    List<OrderView> listByMember(Long memberId, Integer status, int limit, int offset);

    /** 列表页顶部概览：今日成交、今日实收、待支付笔数、今日退款。 */
    OrderView.Summary summary();
}
