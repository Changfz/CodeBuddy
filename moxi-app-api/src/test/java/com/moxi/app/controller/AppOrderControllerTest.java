package com.moxi.app.controller;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.BusinessException;
import com.moxi.common.Result;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.dto.OrderView;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppOrderControllerTest {

    private CreateOrderRequest.Item item(String type, long id, int qty, String price) {
        CreateOrderRequest.Item it = new CreateOrderRequest.Item();
        it.setItemType(type);
        it.setItemId(id);
        it.setQuantity(qty);
        it.setPrice(new BigDecimal(price));
        return it;
    }

    private Order order(long id, long memberId, int status, String payAmount) {
        Order o = new Order();
        o.setId(id);
        o.setMemberId(memberId);
        o.setStatus(status);
        o.setOrderNo("NO" + id);
        o.setPayAmount(new BigDecimal(payAmount));
        return o;
    }

    private MemberCard storedCard(long id, long memberId, String balance) {
        MemberCard c = new MemberCard();
        c.setId(id);
        c.setMemberId(memberId);
        c.setCardType("STORED");
        c.setBalance(new BigDecimal(balance));
        return c;
    }

    // ---------- 下单 ----------

    @Test
    void createIgnoresClientPrice() {
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        CreateOrderRequest req = new CreateOrderRequest();
        // 前端谎报 0.01 元，必须被服务端清空
        req.setItems(List.of(item("GOODS", 5L, 2, "0.01")));
        when(orders.createOrder(any())).thenReturn(order(1L, 1L, 0, "100.00"));
        when(orders.detail(1L)).thenReturn(new OrderView());

        new AppOrderController(orders, cards).create(1L, req);

        verify(orders).createOrder(argThat(r -> {
            assertEquals(1L, r.getMemberId());
            assertEquals("小程序自助", r.getCashier());
            assertEquals(BigDecimal.ZERO, r.getDiscountAmount());
            assertNull(r.getItems().get(0).getPrice(), "客户端价格必须被清空");
            return true;
        }));
    }

    @Test
    void createRejectsProjectItems() {
        // 项目要走预约，直接下单会绕开技师排班
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("PROJECT", 3L, 1, "99")));

        BusinessException e = assertThrows(BusinessException.class,
                () -> new AppOrderController(mock(OrderService.class), mock(MemberCardService.class))
                        .create(1L, req));
        assertTrue(e.getMessage().contains("不支持"));
    }

    @Test
    void createRejectsEmptyCart() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of());
        assertThrows(BusinessException.class,
                () -> new AppOrderController(mock(OrderService.class), mock(MemberCardService.class))
                        .create(1L, req));
    }

    @Test
    void createFillsMissingQuantity() {
        OrderService orders = mock(OrderService.class);
        CreateOrderRequest req = new CreateOrderRequest();
        CreateOrderRequest.Item it = new CreateOrderRequest.Item();
        it.setItemType("GOODS");
        it.setItemId(5L);
        it.setQuantity(null);
        req.setItems(List.of(it));
        when(orders.createOrder(any())).thenReturn(order(1L, 1L, 0, "10"));
        when(orders.detail(1L)).thenReturn(new OrderView());

        new AppOrderController(orders, mock(MemberCardService.class)).create(1L, req);

        verify(orders).createOrder(argThat(r -> r.getItems().get(0).getQuantity() == 1));
    }

    @Test
    void orderTypeFollowsCardPresence() {
        OrderService orders = mock(OrderService.class);
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("GOODS", 1L, 1, "10"), item("CARD", 2L, 1, "500")));
        when(orders.createOrder(any())).thenReturn(order(1L, 1L, 0, "510"));
        when(orders.detail(1L)).thenReturn(new OrderView());

        new AppOrderController(orders, mock(MemberCardService.class)).create(1L, req);

        verify(orders).createOrder(argThat(r -> "CARD".equals(r.getOrderType())));
    }

    // ---------- 越权 ----------

    @Test
    void detailRejectsOtherMembersOrder() {
        OrderService orders = mock(OrderService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 99L, 0, "10"));

        Result<OrderView> r = new AppOrderController(orders, mock(MemberCardService.class))
                .detail(1L, 9L);

        assertEquals(404, r.getCode());
        verify(orders, never()).detail(any());
    }

    @Test
    void payRejectsOtherMembersOrder() {
        OrderService orders = mock(OrderService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 99L, 0, "10"));

        Result<?> r = new AppOrderController(orders, mock(MemberCardService.class))
                .payBalance(1L, 9L);

        assertEquals(404, r.getCode());
        verify(orders, never()).markPaid(any(), any(), any());
    }

    // ---------- 余额支付 ----------

    @Test
    void payBalanceUsesOwnCardAndAdvancesOrder() {
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 0, "80.00"));
        // 会员名下两张储值卡，应挑余额最大的那张
        when(cards.listByMember(1L, 1)).thenReturn(List.of(
                storedCard(1L, 1L, "20.00"), storedCard(2L, 1L, "500.00")));
        when(cards.findById(2L)).thenReturn(storedCard(2L, 1L, "420.00"));
        when(orders.markPaid(9L, new BigDecimal("80.00"), "BALANCE")).thenReturn(true);

        Result<?> r = new AppOrderController(orders, cards).payBalance(1L, 9L);

        assertEquals(0, r.getCode());
        verify(cards).consumeBalance(2L, new BigDecimal("80.00"), "NO9", "小程序自助");
        verify(orders).markPaid(9L, new BigDecimal("80.00"), "BALANCE");
    }

    @Test
    void payBalanceSaysHowMuchShort() {
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 0, "80.00"));
        when(cards.listByMember(1L, 1)).thenReturn(List.of(storedCard(1L, 1L, "30.00")));

        BusinessException e = assertThrows(BusinessException.class,
                () -> new AppOrderController(orders, cards).payBalance(1L, 9L));

        assertTrue(e.getMessage().contains("30"), "要告诉顾客当前余额");
        assertTrue(e.getMessage().contains("80"), "也要告诉顾客还差多少");
        verify(cards, never()).consumeBalance(any(), any(), any(), any());
    }

    @Test
    void payBalanceWithoutStoredCardPromptsRecharge() {
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 0, "80.00"));
        when(cards.listByMember(1L, 1)).thenReturn(List.of());

        BusinessException e = assertThrows(BusinessException.class,
                () -> new AppOrderController(orders, cards).payBalance(1L, 9L));
        assertTrue(e.getMessage().contains("充值"));
    }

    @Test
    void payBalanceIgnoresTimesCard() {
        // 次卡不能当钱花
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        MemberCard times = storedCard(3L, 1L, "999.00");
        times.setCardType("TIMES");
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 0, "80.00"));
        when(cards.listByMember(1L, 1)).thenReturn(List.of(times));

        BusinessException e = assertThrows(BusinessException.class,
                () -> new AppOrderController(orders, cards).payBalance(1L, 9L));
        assertTrue(e.getMessage().contains("充值"));
        verify(cards, never()).consumeBalance(any(), any(), any(), any());
    }

    @Test
    void payBalanceRejectsAlreadyPaidOrder() {
        OrderService orders = mock(OrderService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 1, "80.00"));

        assertThrows(BusinessException.class,
                () -> new AppOrderController(orders, mock(MemberCardService.class))
                        .payBalance(1L, 9L));
    }

    @Test
    void payBalanceReportsOrderNoWhenAdvanceFails() {
        // 钱已经扣了，订单没推进：必须把单号告诉顾客，否则这笔钱无从查起
        OrderService orders = mock(OrderService.class);
        MemberCardService cards = mock(MemberCardService.class);
        when(orders.findById(9L)).thenReturn(order(9L, 1L, 0, "80.00"));
        when(cards.listByMember(1L, 1)).thenReturn(List.of(storedCard(1L, 1L, "500.00")));
        when(orders.markPaid(any(), any(), any())).thenThrow(new RuntimeException("db down"));

        BusinessException e = assertThrows(BusinessException.class,
                () -> new AppOrderController(orders, cards).payBalance(1L, 9L));
        assertTrue(e.getMessage().contains("NO9"), "要带上单号便于对账");
    }

    // ---------- 列表 ----------

    @Test
    void listIsScopedToTokenMember() {
        OrderService orders = mock(OrderService.class);
        when(orders.listByMember(1L, null, 20, 0)).thenReturn(List.of(new OrderView()));

        Result<List<OrderView>> r = new AppOrderController(orders, mock(MemberCardService.class))
                .list(1L, null, 20, 0);

        assertEquals(1, r.getData().size());
        verify(orders).listByMember(1L, null, 20, 0);
    }
}
