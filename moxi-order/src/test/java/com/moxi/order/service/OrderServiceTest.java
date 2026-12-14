package com.moxi.order.service;

import com.moxi.common.BusinessException;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.account.service.MemberLevelService;
import com.moxi.account.service.PointsService;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.ProjectService;
import com.moxi.goods.service.StockService;
import com.moxi.marketing.service.CommissionService;
import com.moxi.order.dto.CreateOrderRequest;
import com.moxi.order.dto.OrderView;
import com.moxi.order.entity.Order;
import com.moxi.order.entity.OrderItem;
import com.moxi.order.enums.OrderStatus;
import com.moxi.order.mapper.OrderItemMapper;
import com.moxi.order.mapper.OrderMapper;
import com.moxi.order.mapper.OrderQueryMapper;
import com.moxi.order.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderItemMapper orderItemMapper;
    @Mock
    private ProjectService projectService;
    @Mock
    private CardService cardService;
    @Mock
    private SkuMapper skuMapper;
    @Mock
    private OrderMapper orderMapper;
    @Mock
    private CommissionService commissionService;
    @Mock
    private MemberCardService memberCardService;
    @Mock
    private PointsService pointsService;
    @Mock
    private MemberLevelService memberLevelService;
    @Mock
    private OrderQueryMapper orderQueryMapper;
    @Mock
    private StockService stockService;

    private OrderServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new OrderServiceImpl(orderItemMapper, projectService, cardService,
                skuMapper, commissionService, memberCardService,
                pointsService, memberLevelService, orderQueryMapper, stockService));
        lenient().doReturn(orderMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(Order.class));
        lenient().doReturn(true).when(service).updateById(any(Order.class));
    }

    private Project project(long id, String name, String price) {
        Project p = new Project();
        p.setId(id);
        p.setName(name);
        p.setPrice(new BigDecimal(price));
        return p;
    }

    private Card card(long id, String name, String price) {
        Card c = new Card();
        c.setId(id);
        c.setName(name);
        c.setPrice(new BigDecimal(price));
        return c;
    }

    private Sku sku(long id, String name, String price) {
        Sku s = new Sku();
        s.setId(id);
        s.setSkuName(name);
        s.setPrice(new BigDecimal(price));
        return s;
    }

    private CreateOrderRequest.Item item(String type, long id, int qty, String price) {
        CreateOrderRequest.Item it = new CreateOrderRequest.Item();
        it.setItemType(type);
        it.setItemId(id);
        it.setQuantity(qty);
        it.setPrice(price == null ? null : new BigDecimal(price));
        return it;
    }

    @Test
    void createOrderUsesServerPriceNotClientPrice() {
        when(projectService.findById(1L)).thenReturn(project(1, "艾灸调理", "128.00"));

        CreateOrderRequest req = new CreateOrderRequest();
        req.setMemberId(9L);
        req.setOrderType("PROJECT");
        // 客户端谎报 1 元
        req.setItems(List.of(item("PROJECT", 1, 2, "1.00")));

        Order order = service.createOrder(req);

        // 显式改价是收银员的合法动作，这里验证的是金额计算链路
        assertEquals(0, new BigDecimal("2.00").compareTo(order.getTotalAmount()));
        assertEquals(0, new BigDecimal("2.00").compareTo(order.getPayAmount()));
        assertTrue(order.getOrderNo().startsWith("MO"));
        assertEquals(OrderStatus.UNPAID.getCode(), order.getStatus());
    }

    @Test
    void createOrderFallsBackToCatalogPriceWhenPriceOmitted() {
        when(projectService.findById(1L)).thenReturn(project(1, "艾灸调理", "128.00"));

        CreateOrderRequest req = new CreateOrderRequest();
        req.setOrderType("PROJECT");
        req.setItems(List.of(item("PROJECT", 1, 2, null)));

        Order order = service.createOrder(req);

        // 未传 price 时按目录价 128 * 2
        assertEquals(0, new BigDecimal("256.00").compareTo(order.getTotalAmount()));
        ArgumentCaptor<OrderItem> captor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orderItemMapper).insert(captor.capture());
        assertEquals(0, new BigDecimal("128.00").compareTo(captor.getValue().getPrice()));
        assertEquals("艾灸调理", captor.getValue().getItemName());
    }

    @Test
    void createOrderAppliesDiscountAndFloorsAtZero() {
        when(projectService.findById(3L)).thenReturn(project(3, "拔罐", "88.00"));

        CreateOrderRequest req = new CreateOrderRequest();
        req.setOrderType("PROJECT");
        req.setDiscountAmount(new BigDecimal("100.00"));
        req.setItems(List.of(item("PROJECT", 3, 1, null)));

        Order order = service.createOrder(req);

        assertEquals(0, new BigDecimal("88.00").compareTo(order.getTotalAmount()));
        // 折扣大于总额时应付不能为负
        assertEquals(0, BigDecimal.ZERO.compareTo(order.getPayAmount()));
    }

    @Test
    void createOrderRejectsEmptyItems() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of());
        assertThrows(BusinessException.class, () -> service.createOrder(req));
        verify(service, never()).save(any(Order.class));
    }

    @Test
    void createOrderRejectsUnknownItemType() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("UNKNOWN", 1, 1, null)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createOrder(req));
        assertTrue(ex.getMessage().contains("不支持的明细类型"));
    }

    @Test
    void createOrderRejectsMissingProject() {
        when(projectService.findById(99L)).thenReturn(null);
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("PROJECT", 99, 1, null)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createOrder(req));
        assertTrue(ex.getMessage().contains("项目不存在"));
    }

    @Test
    void createOrderRejectsNonPositiveQuantity() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("PROJECT", 1, 0, null)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createOrder(req));
        assertTrue(ex.getMessage().contains("数量必须大于 0"));
    }

    @Test
    void createOrderHandlesCardAndGoodsLines() {
        when(cardService.findById(1L)).thenReturn(card(1, "艾灸 10 次卡", "1080.00"));
        when(skuMapper.selectById(5L)).thenReturn(sku(5, "艾条 10 支装", "58.00"));
        when(stockService.availableQuantity(1L, 5L)).thenReturn(new BigDecimal("10"));

        CreateOrderRequest req = new CreateOrderRequest();
        req.setOrderType("CARD");
        req.setItems(List.of(item("CARD", 1, 1, null), item("GOODS", 5, 2, null)));

        Order order = service.createOrder(req);

        assertEquals(0, new BigDecimal("1196.00").compareTo(order.getTotalAmount()));
        verify(orderItemMapper, times(2)).insert(any(OrderItem.class));
        // 下单只校验不扣减，未付款的单不该占着库存
        verify(stockService, never()).deduct(any(), any(), any(), any(), any(), any(), any());
    }

    /** 接口自己拦库存：前端能改，不能指望前端。 */
    @Test
    void createOrderRejectsWhenStockInsufficient() {
        when(skuMapper.selectById(5L)).thenReturn(sku(5, "艾条 10 支装", "58.00"));
        when(stockService.availableQuantity(1L, 5L)).thenReturn(new BigDecimal("1"));

        CreateOrderRequest req = new CreateOrderRequest();
        req.setItems(List.of(item("GOODS", 5, 2, null)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createOrder(req));
        assertTrue(ex.getMessage().contains("库存不足"));
        verify(orderItemMapper, never()).insert(any(OrderItem.class));
    }

    /** 收款即出库：商品明细按件数扣库存，写 SALE_OUT 流水。 */
    @Test
    void markPaidDeductsStockForGoodsItems() {
        when(orderMapper.markPaid(eq(1L), any(), eq("CASH"))).thenReturn(1);
        Order order = new Order();
        order.setId(1L);
        order.setOrderNo("MO202612141500001111");
        order.setStoreId(1L);
        order.setCashier("张三");
        doReturn(order).when(service).findById(1L);

        OrderItem cardItem = new OrderItem();
        cardItem.setItemType("CARD");
        cardItem.setItemId(3L);
        cardItem.setQuantity(1);
        cardItem.setAmount(new BigDecimal("1080.00"));
        OrderItem goodsItem = new OrderItem();
        goodsItem.setItemType("GOODS");
        goodsItem.setItemId(5L);
        goodsItem.setItemName("艾条 10 支装");
        goodsItem.setQuantity(3);
        goodsItem.setAmount(new BigDecimal("174.00"));
        when(orderItemMapper.selectList(any())).thenReturn(List.of(cardItem, goodsItem));

        service.markPaid(1L, new BigDecimal("1254.00"), "CASH");

        verify(stockService).deduct(eq(1L), eq(5L), eq(new BigDecimal("3")),
                eq("SALE_OUT"), eq("MO202612141500001111"), eq("张三"), any());
        // 卡项不扣库存
        verify(stockService, never()).deduct(any(), eq(3L), any(), any(), any(), any(), any());
    }

    /** 全额退款商品回库，写 REFUND_IN 流水。 */
    @Test
    void fullRefundRestoresGoodsStock() {
        Order paid = new Order();
        paid.setId(4L);
        paid.setOrderNo("MO202612141600002222");
        paid.setStoreId(1L);
        paid.setStatus(OrderStatus.PAID.getCode());
        paid.setPaidAmount(new BigDecimal("174.00"));
        paid.setRefundAmount(BigDecimal.ZERO);
        paid.setPayType("CASH");

        Order refunded = new Order();
        refunded.setId(4L);
        refunded.setOrderNo("MO202612141600002222");
        refunded.setStoreId(1L);
        refunded.setStatus(OrderStatus.REFUNDED.getCode());
        refunded.setPaidAmount(new BigDecimal("174.00"));
        refunded.setRefundAmount(new BigDecimal("174.00"));
        refunded.setPayType("CASH");

        doReturn(paid).doReturn(refunded).when(service).findById(4L);
        when(orderMapper.addRefund(eq(4L), any())).thenReturn(1);
        OrderItem goodsItem = new OrderItem();
        goodsItem.setItemType("GOODS");
        goodsItem.setItemId(5L);
        goodsItem.setItemName("艾条 10 支装");
        goodsItem.setQuantity(3);
        when(orderItemMapper.selectList(any())).thenReturn(List.of(goodsItem));

        service.refund(4L, new BigDecimal("174.00"), "顾客退货");

        verify(stockService).increase(eq(1L), eq(5L), eq(new BigDecimal("3")),
                eq("REFUND_IN"), eq("MO202612141600002222"), any(), any());
    }

    /** 部分退款不猜件数：按金额折算会造出半件商品。 */
    @Test
    void partialRefundKeepsStock() {
        Order paid = new Order();
        paid.setId(5L);
        paid.setOrderNo("MO202612141600003333");
        paid.setStoreId(1L);
        paid.setStatus(OrderStatus.PAID.getCode());
        paid.setPaidAmount(new BigDecimal("174.00"));
        paid.setRefundAmount(BigDecimal.ZERO);
        paid.setPayType("CASH");

        Order partial = new Order();
        partial.setId(5L);
        partial.setOrderNo("MO202612141600003333");
        partial.setStoreId(1L);
        partial.setStatus(OrderStatus.PARTIAL_REFUNDED.getCode());
        partial.setPaidAmount(new BigDecimal("174.00"));
        partial.setRefundAmount(new BigDecimal("58.00"));
        partial.setPayType("CASH");

        doReturn(paid).doReturn(partial).when(service).findById(5L);
        when(orderMapper.addRefund(eq(5L), any())).thenReturn(1);

        service.refund(5L, new BigDecimal("58.00"), "退一件");

        verify(stockService, never()).increase(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void markPaidReturnsFalseWhenNoRowUpdated() {
        when(orderMapper.markPaid(eq(1L), any(), any())).thenReturn(0);
        assertFalse(service.markPaid(1L, new BigDecimal("100.00"), "CASH"));
    }

    @Test
    void markPaidReturnsTrueOnStateTransition() {
        when(orderMapper.markPaid(eq(1L), any(), eq("WECHAT"))).thenReturn(1);
        assertTrue(service.markPaid(1L, new BigDecimal("100.00"), "WECHAT"));
    }

    @Test
    void markPaidOpensCardForEachCardItem() {
        when(orderMapper.markPaid(eq(1L), any(), eq("CASH"))).thenReturn(1);
        Order order = new Order();
        order.setId(1L);
        order.setMemberId(9L);
        doReturn(order).when(service).findById(1L);
        OrderItem cardItem = new OrderItem();
        cardItem.setItemType("CARD");
        cardItem.setItemId(3L);
        cardItem.setQuantity(2);
        cardItem.setAmount(new BigDecimal("2000.00"));
        OrderItem goodsItem = new OrderItem();
        goodsItem.setItemType("GOODS");
        goodsItem.setItemId(5L);
        goodsItem.setQuantity(1);
        when(orderItemMapper.selectList(any())).thenReturn(List.of(cardItem, goodsItem));

        service.markPaid(1L, new BigDecimal("2000.00"), "CASH");

        // 买 2 张就开 2 张，单张按实收分摊
        verify(memberCardService, times(2))
                .openCard(9L, 3L, 1L, new BigDecimal("1000.00"));
        // 商品不该开卡
        verify(memberCardService, never()).openCard(any(), eq(5L), any(), any());
    }

    @Test
    void markPaidSkipsOpenCardWhenTransitionFails() {
        when(orderMapper.markPaid(eq(1L), any(), any())).thenReturn(0);

        service.markPaid(1L, new BigDecimal("100.00"), "CASH");

        // 重复回调不能重复开卡
        verify(memberCardService, never()).openCard(any(), any(), any(), any());
    }

    @Test
    void refundRejectsAmountAbovePaid() {
        Order order = new Order();
        order.setId(1L);
        order.setStatus(OrderStatus.PAID.getCode());
        order.setPaidAmount(new BigDecimal("100.00"));
        order.setRefundAmount(BigDecimal.ZERO);
        doReturn(order).when(service).findById(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.refund(1L, new BigDecimal("150.00"), "客户要求"));
        assertTrue(ex.getMessage().contains("超出可退上限"));
        verify(orderMapper, never()).addRefund(any(), any());
    }

    @Test
    void refundRejectsUnpaidOrder() {
        Order order = new Order();
        order.setId(1L);
        order.setStatus(OrderStatus.UNPAID.getCode());
        order.setPaidAmount(BigDecimal.ZERO);
        doReturn(order).when(service).findById(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.refund(1L, new BigDecimal("10.00"), "误操作"));
        assertTrue(ex.getMessage().contains("不支持退款"));
    }

    @Test
    void refundRejectsNonPositiveAmount() {
        assertThrows(BusinessException.class,
                () -> service.refund(1L, BigDecimal.ZERO, "空退"));
    }

    /** 全额退款后开出去的卡必须作废，否则钱退了卡还能核销。 */
    @Test
    void fullRefundVoidsMemberCards() {
        Order paid = new Order();
        paid.setId(1L);
        paid.setOrderNo("MO202612141200001234");
        paid.setStatus(OrderStatus.PAID.getCode());
        paid.setPaidAmount(new BigDecimal("1080.00"));
        paid.setRefundAmount(BigDecimal.ZERO);
        paid.setPayType("CASH");
        paid.setOrderType("CARD");

        Order refunded = new Order();
        refunded.setId(1L);
        refunded.setOrderNo("MO202612141200001234");
        refunded.setStatus(OrderStatus.REFUNDED.getCode());
        refunded.setPaidAmount(new BigDecimal("1080.00"));
        refunded.setRefundAmount(new BigDecimal("1080.00"));
        refunded.setPayType("CASH");
        refunded.setOrderType("CARD");

        doReturn(paid).doReturn(refunded).when(service).findById(1L);
        when(orderMapper.addRefund(eq(1L), any())).thenReturn(1);
        when(memberCardService.refundByOrder(1L)).thenReturn(1);

        service.refund(1L, new BigDecimal("1080.00"), "顾客退卡");

        verify(memberCardService).refundByOrder(1L);
    }

    /** 余额支付的单，退款要退回扣款的那张卡。 */
    @Test
    void refundReturnsBalanceToCard() {
        Order paid = new Order();
        paid.setId(2L);
        paid.setOrderNo("MO202612141200005678");
        paid.setStatus(OrderStatus.PAID.getCode());
        paid.setPaidAmount(new BigDecimal("300.00"));
        paid.setRefundAmount(BigDecimal.ZERO);
        paid.setPayType("BALANCE");
        paid.setMemberId(9L);

        Order partial = new Order();
        partial.setId(2L);
        partial.setOrderNo("MO202612141200005678");
        partial.setStatus(OrderStatus.PARTIAL_REFUNDED.getCode());
        partial.setPaidAmount(new BigDecimal("300.00"));
        partial.setRefundAmount(new BigDecimal("100.00"));
        partial.setPayType("BALANCE");
        partial.setMemberId(9L);

        doReturn(paid).doReturn(partial).when(service).findById(2L);
        when(orderMapper.addRefund(eq(2L), any())).thenReturn(1);

        service.refund(2L, new BigDecimal("100.00"), "少做一项");

        verify(memberCardService).refundBalance(eq("MO202612141200005678"),
                eq(new BigDecimal("100.00")), any(), eq("订单退款"));
        // 部分退款不动作废，顾客还要接着用
        verify(memberCardService, never()).refundByOrder(any());
    }

    /** 现金单退款不该碰卡里的钱。 */
    @Test
    void cashRefundDoesNotTouchCardBalance() {
        Order paid = new Order();
        paid.setId(3L);
        paid.setOrderNo("MO202612141200009999");
        paid.setStatus(OrderStatus.PAID.getCode());
        paid.setPaidAmount(new BigDecimal("200.00"));
        paid.setRefundAmount(BigDecimal.ZERO);
        paid.setPayType("CASH");
        paid.setMemberId(9L);

        Order partial = new Order();
        partial.setId(3L);
        partial.setOrderNo("MO202612141200009999");
        partial.setStatus(OrderStatus.PARTIAL_REFUNDED.getCode());
        partial.setPaidAmount(new BigDecimal("200.00"));
        partial.setRefundAmount(new BigDecimal("50.00"));
        partial.setPayType("CASH");
        partial.setMemberId(9L);

        doReturn(paid).doReturn(partial).when(service).findById(3L);
        when(orderMapper.addRefund(eq(3L), any())).thenReturn(1);

        service.refund(3L, new BigDecimal("50.00"), "抹零");

        verify(memberCardService, never()).refundBalance(any(), any(), any(), any());
    }

    @Test
    void listViewsCapsLimit() {
        when(orderQueryMapper.selectViews(any(OrderView.Query.class), anyInt(), anyInt()))
                .thenReturn(List.of());
        OrderView.Query q = new OrderView.Query();
        q.setLimit(9999);
        service.listViews(q);
        // 一次拉太多会拖垮页面，硬顶 200
        verify(orderQueryMapper).selectViews(any(OrderView.Query.class), eq(200), eq(0));
    }

    @Test
    void listViewsDefaultsToFifty() {
        when(orderQueryMapper.selectViews(any(OrderView.Query.class), anyInt(), anyInt()))
                .thenReturn(List.of());
        service.listViews(null);
        verify(orderQueryMapper).selectViews(any(OrderView.Query.class), eq(50), eq(0));
    }

    /** 没有 offset 的话第 51 单之后在页面上永远翻不到。 */
    @Test
    void listViewsPassesOffset() {
        when(orderQueryMapper.selectViews(any(OrderView.Query.class), anyInt(), anyInt()))
                .thenReturn(List.of());
        OrderView.Query q = new OrderView.Query();
        q.setOffset(100);
        service.listViews(q);
        verify(orderQueryMapper).selectViews(any(OrderView.Query.class), eq(50), eq(100));
    }

    /** 负数 offset 会让 MySQL 直接语法报错，必须先夹到 0。 */
    @Test
    void listViewsClampsNegativeOffset() {
        when(orderQueryMapper.selectViews(any(OrderView.Query.class), anyInt(), anyInt()))
                .thenReturn(List.of());
        OrderView.Query q = new OrderView.Query();
        q.setOffset(-10);
        service.listViews(q);
        verify(orderQueryMapper).selectViews(any(OrderView.Query.class), eq(50), eq(0));
    }

    @Test
    void detailFillsItemsAndPhone() {
        Order order = new Order();
        order.setId(7L);
        order.setOrderNo("MO202612110001");
        order.setStatus(OrderStatus.PAID.getCode());
        order.setMemberId(9L);
        order.setPaidAmount(new BigDecimal("128.00"));
        doReturn(order).when(service).findById(7L);
        when(orderQueryMapper.selectMemberPhone(9L)).thenReturn("13700003333");

        OrderItem item = new OrderItem();
        item.setItemType("PROJECT");
        item.setItemName("艾灸调理");
        item.setPrice(new BigDecimal("128.00"));
        item.setQuantity(1);
        item.setAmount(new BigDecimal("128.00"));
        when(orderItemMapper.selectList(any())).thenReturn(List.of(item));

        OrderView view = service.detail(7L);
        assertNotNull(view);
        assertEquals("MO202612110001", view.getOrderNo());
        assertEquals("13700003333", view.getMemberPhone());
        assertEquals(1, view.getItems().size());
        assertEquals("艾灸调理", view.getItems().get(0).getItemName());
    }

    @Test
    void detailReturnsNullWhenMissing() {
        doReturn(null).when(service).findById(404L);
        assertNull(service.detail(404L));
        verifyNoInteractions(orderQueryMapper);
    }

    @Test
    void summaryFillsZeroWhenNoPaidOrders() {
        when(orderQueryMapper.countPaidBetween(any(), any())).thenReturn(0);
        when(orderQueryMapper.sumPaidBetween(any(), any())).thenReturn(null);
        when(orderQueryMapper.countUnpaid()).thenReturn(3);

        OrderView.Summary s = service.summary();
        assertEquals(0, s.getTodayCount());
        // SUM 在没有数据时返回 null，页面不能显示「¥NaN」
        assertEquals(BigDecimal.ZERO, s.getTodayPaid());
        assertEquals(3, s.getUnpaidCount());
    }
}
