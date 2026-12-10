package com.moxi.appointment.service;

import com.moxi.account.entity.MemberCard;
import com.moxi.account.service.MemberCardService;
import com.moxi.appointment.dto.CheckoutRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Checkout;
import com.moxi.appointment.enums.AppointmentStatus;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.CheckoutMapper;
import com.moxi.appointment.service.impl.CheckoutServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Project;
import com.moxi.goods.service.ProjectService;
import com.moxi.goods.service.StockService;
import com.moxi.marketing.service.CommissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceTest {

    @Mock
    private MemberCardService memberCardService;
    @Mock
    private StockService stockService;
    @Mock
    private ProjectService projectService;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private CheckoutMapper checkoutMapper;
    @Mock
    private CommissionService commissionService;

    private CheckoutServiceImpl service;

    @BeforeEach
    void setUp() {
        service = spy(new CheckoutServiceImpl(memberCardService, stockService,
                projectService, appointmentMapper, commissionService));
        lenient().doReturn(checkoutMapper).when(service).getBaseMapper();
        lenient().doReturn(true).when(service).save(any(Checkout.class));
        lenient().doReturn(true).when(service).updateById(any(Checkout.class));
        // 扣次前会先查卡校验归属，默认给一张属于会员 9 的卡
        lenient().when(memberCardService.findById(any())).thenReturn(cardOf(9L));
    }

    private Project project() {
        Project p = new Project();
        p.setId(1L);
        p.setName("艾灸调理");
        p.setDurationMin(60);
        return p;
    }

    private MemberCard cardOf(long memberId) {
        MemberCard mc = new MemberCard();
        mc.setId(100L);
        mc.setMemberId(memberId);
        mc.setRemainingTimes(8);
        return mc;
    }

    private CheckoutRequest baseRequest() {
        CheckoutRequest req = new CheckoutRequest();
        req.setMemberId(9L);
        req.setProjectId(1L);
        req.setMemberCardId(100L);
        req.setDeductTimes(1);
        req.setOperator("admin");
        return req;
    }

    @Test
    void checkoutDeductsTimesAndClosesAppointment() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.consumeTimes(eq(100L), eq(1), anyString(), eq("admin")))
                .thenReturn(cardOf(9L));
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.ARRIVED.getCode());
        when(appointmentMapper.selectById(50L)).thenReturn(app);
        when(appointmentMapper.transit(50L, AppointmentStatus.ARRIVED.getCode(),
                AppointmentStatus.COMPLETED.getCode())).thenReturn(1);

        CheckoutRequest req = baseRequest();
        req.setAppointmentId(50L);
        Checkout result = service.checkout(req);

        assertEquals(1, result.getStatus());
        assertNotNull(result.getCheckoutTime());
        assertEquals("艾灸调理", result.getProjectName());
        assertTrue(result.getCheckoutNo().startsWith("HS"));
        verify(memberCardService).consumeTimes(100L, 1, result.getCheckoutNo(), "admin");
        verify(appointmentMapper).transit(50L, AppointmentStatus.ARRIVED.getCode(),
                AppointmentStatus.COMPLETED.getCode());
    }

    @Test
    void checkoutRejectsCardOwnedByAnotherMember() {
        when(projectService.findById(1L)).thenReturn(project());
        // 卡属于会员 999，不是当前会员 9
        when(memberCardService.findById(100L)).thenReturn(cardOf(999L));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.checkout(baseRequest()));
        assertTrue(ex.getMessage().contains("不属于当前会员"));
        // 归属不对必须一次都不扣
        verify(memberCardService, never()).consumeTimes(any(), anyInt(), anyString(), anyString());
    }

    @Test
    void checkoutRejectsMissingCard() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.findById(100L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.checkout(baseRequest()));
        assertTrue(ex.getMessage().contains("会员卡不存在"));
        verify(memberCardService, never()).consumeTimes(any(), anyInt(), anyString(), anyString());
    }

    @Test
    void checkoutRejectsDeductTimesWithoutCard() {
        // 只传次数不传卡：以前会静默记账，次数没扣业绩照算，属于资损
        CheckoutRequest req = baseRequest();
        req.setMemberCardId(null);
        req.setDeductTimes(2);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.checkout(req));
        assertTrue(ex.getMessage().contains("扣次必须指定会员卡"));
        verify(memberCardService, never()).consumeTimes(any(), anyInt(), anyString(), anyString());
    }

    @Test
    void checkoutRejectsNegativeDeductTimes() {
        CheckoutRequest req = baseRequest();
        req.setDeductTimes(-1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.checkout(req));
        assertTrue(ex.getMessage().contains("不能为负"));
    }

    @Test
    void checkoutRejectsWhenTimesInsufficient() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.consumeTimes(any(), anyInt(), anyString(), anyString()))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL, "剩余次数不足"));

        assertThrows(BusinessException.class, () -> service.checkout(baseRequest()));
        // 扣次失败不应继续扣库存
        verify(stockService, never()).deduct(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void checkoutDeductsMaterials() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.consumeTimes(any(), anyInt(), anyString(), anyString()))
                .thenReturn(cardOf(9L));

        CheckoutRequest req = baseRequest();
        CheckoutRequest.Material m = new CheckoutRequest.Material();
        m.setSkuId(5L);
        m.setQuantity(2);
        req.setMaterials(List.of(m));

        service.checkout(req);

        verify(stockService).deduct(eq(1L), eq(5L), eq(new BigDecimal("2")),
                eq("SERVICE_CONSUME"), anyString(), eq("admin"), anyString());
    }

    @Test
    void checkoutRejectsInvalidMaterial() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.consumeTimes(any(), anyInt(), anyString(), anyString()))
                .thenReturn(cardOf(9L));

        CheckoutRequest req = baseRequest();
        CheckoutRequest.Material m = new CheckoutRequest.Material();
        m.setSkuId(5L);
        m.setQuantity(0);
        req.setMaterials(List.of(m));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.checkout(req));
        assertTrue(ex.getMessage().contains("耗材明细不合法"));
    }

    @Test
    void checkoutRejectsPendingAppointment() {
        when(projectService.findById(1L)).thenReturn(project());
        when(memberCardService.consumeTimes(any(), anyInt(), anyString(), anyString()))
                .thenReturn(cardOf(9L));
        Appointment app = new Appointment();
        app.setId(50L);
        app.setStatus(AppointmentStatus.PENDING.getCode());
        when(appointmentMapper.selectById(50L)).thenReturn(app);

        CheckoutRequest req = baseRequest();
        req.setAppointmentId(50L);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.checkout(req));
        assertTrue(ex.getMessage().contains("不能核销"));
    }

    @Test
    void checkoutRequiresProjectOrCard() {
        CheckoutRequest req = new CheckoutRequest();
        req.setMemberId(9L);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.checkout(req));
        assertTrue(ex.getMessage().contains("至少填一项"));
    }

    @Test
    void revokeRestoresTimes() {
        Checkout c = new Checkout();
        c.setId(70L);
        c.setStatus(1);
        c.setMemberCardId(100L);
        c.setDeductTimes(2);
        c.setCheckoutNo("HS-1");
        doReturn(c).when(service).findById(70L);

        Checkout result = service.revoke(70L, "客户取消", "admin");

        assertEquals(2, result.getStatus());
        verify(memberCardService).restoreTimes(eq(100L), eq(2), eq("HS-1"), eq("admin"), anyString());
    }

    @Test
    void revokeRejectsAlreadyRevoked() {
        Checkout c = new Checkout();
        c.setId(70L);
        c.setStatus(2);
        doReturn(c).when(service).findById(70L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.revoke(70L, "重复撤销", "admin"));
        assertTrue(ex.getMessage().contains("只有已核销的单据"));
        verify(memberCardService, never()).restoreTimes(any(), anyInt(), any(), any(), any());
    }
}
