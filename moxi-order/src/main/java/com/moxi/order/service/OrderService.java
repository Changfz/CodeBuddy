package com.moxi.order.service;

import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.entity.Order;

import java.math.BigDecimal;

public interface OrderService {

    /**
     * 收银下单：计算金额、落订单与明细，状态为待支付。
     * 项目/卡项/商品的价格以服务端为准，只有收银员显式改价才采用请求价格。
     */
    Order createOrder(CreateOrderRequest request);

    Order findByNo(String orderNo);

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
}
