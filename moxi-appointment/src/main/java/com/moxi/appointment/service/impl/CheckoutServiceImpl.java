package com.moxi.appointment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.service.MemberCardService;
import com.moxi.appointment.dto.CheckoutRequest;
import com.moxi.appointment.entity.Appointment;
import com.moxi.appointment.entity.Checkout;
import com.moxi.appointment.enums.AppointmentStatus;
import com.moxi.appointment.mapper.AppointmentMapper;
import com.moxi.appointment.mapper.CheckoutMapper;
import com.moxi.appointment.service.CheckoutService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Project;
import com.moxi.goods.enums.InvBizType;
import com.moxi.goods.service.ProjectService;
import com.moxi.goods.service.StockService;
import com.moxi.marketing.service.CommissionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 到店核销：扣卡次数、扣耗材库存、关闭预约、计提提成在同一事务内完成。
 */
@Service
public class CheckoutServiceImpl extends ServiceImpl<CheckoutMapper, Checkout>
        implements CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutServiceImpl.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final MemberCardService memberCardService;
    private final StockService stockService;
    private final ProjectService projectService;
    private final AppointmentMapper appointmentMapper;
    private final CommissionService commissionService;

    public CheckoutServiceImpl(MemberCardService memberCardService,
                               StockService stockService,
                               ProjectService projectService,
                               AppointmentMapper appointmentMapper,
                               CommissionService commissionService) {
        this.memberCardService = memberCardService;
        this.stockService = stockService;
        this.projectService = projectService;
        this.appointmentMapper = appointmentMapper;
        this.commissionService = commissionService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Checkout checkout(CheckoutRequest request) {
        log.info("核销开始 member={} appointment={} project={} card={} times={}",
                request.getMemberId(), request.getAppointmentId(), request.getProjectId(),
                request.getMemberCardId(), request.getDeductTimes());
        if (request.getMemberId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员不能为空");
        }
        if (request.getProjectId() == null && request.getMemberCardId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "项目与会员卡至少填一项");
        }
        // 扣次必须指明哪张卡：否则 deductTimes 会白记账（次数没扣、业绩却按次算），
        // 会员下次到店会发现卡没扣但流水显示扣过。宁可报错也不静默吞掉。
        if (request.getMemberCardId() == null
                && request.getDeductTimes() != null && request.getDeductTimes() > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "扣次必须指定会员卡");
        }
        if (request.getDeductTimes() != null && request.getDeductTimes() < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "扣次数量不能为负");
        }

        Checkout checkout = new Checkout();
        checkout.setCheckoutNo(generateNo());
        checkout.setStoreId(request.getStoreId() == null ? 1L : request.getStoreId());
        checkout.setMemberId(request.getMemberId());
        checkout.setAppointmentId(request.getAppointmentId());
        checkout.setProjectId(request.getProjectId());
        checkout.setMemberCardId(request.getMemberCardId());
        checkout.setDeductTimes(request.getDeductTimes() == null ? 0 : request.getDeductTimes());
        checkout.setTherapistId(request.getTherapistId());
        checkout.setTherapistName(request.getTherapistName());
        checkout.setOperator(request.getOperator());
        checkout.setRemark(request.getRemark());
        checkout.setStatus(0);
        this.save(checkout);

        if (request.getProjectId() != null) {
            Project project = projectService.findById(request.getProjectId());
            if (project == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + request.getProjectId());
            }
            checkout.setProjectName(project.getName());
        }

        // 1) 扣卡次数：先校验归属再扣，避免扣了别人的卡再回滚（回滚虽安全，但白占行锁）
        if (request.getMemberCardId() != null && checkout.getDeductTimes() > 0) {
            MemberCard owned = memberCardService.findById(request.getMemberCardId());
            if (owned == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "会员卡不存在");
            }
            if (!owned.getMemberId().equals(request.getMemberId())) {
                log.warn("核销被拒：会员卡归属不符 card={} cardMember={} member={}",
                        request.getMemberCardId(), owned.getMemberId(), request.getMemberId());
                throw new BusinessException(ErrorCode.PARAM_ERROR, "该卡不属于当前会员");
            }
            memberCardService.consumeTimes(
                    request.getMemberCardId(), checkout.getDeductTimes(),
                    checkout.getCheckoutNo(), request.getOperator());
        }

        // 2) 扣耗材库存
        if (request.getMaterials() != null) {
            for (CheckoutRequest.Material m : request.getMaterials()) {
                if (m.getSkuId() == null || m.getQuantity() == null || m.getQuantity() <= 0) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "耗材明细不合法");
                }
                stockService.deduct(checkout.getStoreId(), m.getSkuId(),
                        BigDecimal.valueOf(m.getQuantity()),
                        InvBizType.SERVICE_CONSUME.name(), checkout.getCheckoutNo(),
                        request.getOperator(), "核销消耗耗材");
            }
        }

        // 3) 关闭预约：只有已确认/已到店的才能完成
        if (request.getAppointmentId() != null) {
            Appointment app = appointmentMapper.selectById(request.getAppointmentId());
            if (app == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "预约不存在");
            }
            int from = app.getStatus();
            if (from != AppointmentStatus.CONFIRMED.getCode()
                    && from != AppointmentStatus.ARRIVED.getCode()) {
                log.warn("核销被拒：预约状态不允许 appointment={} status={}",
                        app.getId(), from);
                throw new BusinessException(ErrorCode.PARAM_ERROR, "预约当前状态不能核销");
            }
            appointmentMapper.transit(app.getId(), from, AppointmentStatus.COMPLETED.getCode());
        }

        checkout.setStatus(1);
        checkout.setCheckoutTime(LocalDateTime.now());
        this.updateById(checkout);

        accrueCommission(checkout);
        log.info("核销完成 no={} member={} times={}",
                checkout.getCheckoutNo(), checkout.getMemberId(), checkout.getDeductTimes());
        return checkout;
    }

    @Override
    public Checkout findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Checkout>().eq(Checkout::getId, id));
    }

    @Override
    public Checkout findByNo(String checkoutNo) {
        return this.getOne(new LambdaQueryWrapper<Checkout>()
                .eq(Checkout::getCheckoutNo, checkoutNo));
    }

    @Override
    public List<Checkout> listByMember(Long memberId) {
        return this.list(new LambdaQueryWrapper<Checkout>()
                .eq(Checkout::getMemberId, memberId)
                .orderByDesc(Checkout::getId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Checkout revoke(Long checkoutId, String reason, String operator) {
        Checkout checkout = findById(checkoutId);
        if (checkout == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "核销单不存在");
        }
        if (checkout.getStatus() == null || checkout.getStatus() != 1) {
            log.warn("撤销核销被拒：状态不允许 checkoutId={} status={}",
                    checkoutId, checkout.getStatus());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "只有已核销的单据可以撤销");
        }
        // 退回次数：走充值式补次，留独立流水便于对账
        if (checkout.getMemberCardId() != null && checkout.getDeductTimes() > 0) {
            memberCardService.restoreTimes(checkout.getMemberCardId(),
                    checkout.getDeductTimes(), checkout.getCheckoutNo(), operator,
                    "撤销核销退回次数：" + reason);
        }
        checkout.setStatus(2);
        checkout.setRemark((checkout.getRemark() == null ? "" : checkout.getRemark() + "；")
                + "撤销：" + reason);
        this.updateById(checkout);
        // 核销作废，对应提成一并作废，避免已撤销的单子还挂业绩
        commissionService.voidByBiz("CHECKOUT", checkout.getCheckoutNo(), reason);
        log.info("核销撤销成功 checkoutId={} no={} member={} times={} reason={}",
                checkoutId, checkout.getCheckoutNo(), checkout.getMemberId(),
                checkout.getDeductTimes(), reason);
        return checkout;
    }

    /**
     * 核销即计提技师项目提成。基数取项目单价 × 本次次数，
     * 未指定技师或项目为空时不计提。
     */
    private void accrueCommission(Checkout checkout) {
        if (checkout.getTherapistId() == null || checkout.getProjectId() == null) {
            return;
        }
        Project project = projectService.findById(checkout.getProjectId());
        if (project == null || project.getPrice() == null) {
            return;
        }
        if (project.getCommissionEligible() != null && project.getCommissionEligible() == 0) {
            return;
        }
        int times = checkout.getDeductTimes() == null || checkout.getDeductTimes() <= 0
                ? 1 : checkout.getDeductTimes();
        commissionService.accrue(checkout.getStoreId(), "CHECKOUT", checkout.getCheckoutNo(),
                checkout.getId(), "PROJECT", project.getId(), project.getName(),
                checkout.getTherapistId(), checkout.getTherapistName(), checkout.getMemberId(),
                project.getPrice().multiply(BigDecimal.valueOf(times)), times,
                checkout.getCheckoutTime() == null ? LocalDateTime.now() : checkout.getCheckoutTime());
    }

    private String generateNo() {
        return "HS" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
