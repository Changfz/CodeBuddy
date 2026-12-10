package com.moxi.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import com.moxi.pay.entity.CallbackLog;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
import com.moxi.pay.mapper.CallbackLogMapper;
import com.moxi.pay.mapper.PaymentMapper;
import com.moxi.pay.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class PaymentServiceImpl extends ServiceImpl<PaymentMapper, Payment>
        implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderService orderService;
    private final CallbackLogMapper callbackLogMapper;

    public PaymentServiceImpl(OrderService orderService, CallbackLogMapper callbackLogMapper) {
        this.orderService = orderService;
        this.callbackLogMapper = callbackLogMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Payment createPayment(Long orderId, String payType, BigDecimal amount) {
        Order order = orderService.findById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在，id=" + orderId);
        }
        if (order.getStatus() == null || order.getStatus() != 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单不是待支付状态，无法发起支付");
        }

        // 复用未完成的支付单，避免用户重复点支付产生多条待支付记录
        Payment existing = this.getOne(new LambdaQueryWrapper<Payment>()
                .eq(Payment::getOrderId, orderId)
                .eq(Payment::getStatus, PaymentStatus.PENDING.getCode())
                .orderByDesc(Payment::getId)
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }

        BigDecimal payAmount = amount == null ? order.getPayAmount() : amount;
        if (payAmount == null || payAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "支付金额必须大于 0");
        }

        Payment payment = new Payment();
        payment.setPayNo(generatePayNo());
        payment.setOrderId(order.getId());
        payment.setOrderNo(order.getOrderNo());
        payment.setStoreId(order.getStoreId());
        payment.setMemberId(order.getMemberId());
        payment.setPayType(payType);
        payment.setAmount(payAmount);
        payment.setStatus(PaymentStatus.PENDING.getCode());
        this.save(payment);
        return payment;
    }

    @Override
    public Payment findByNo(String payNo) {
        return this.getOne(new LambdaQueryWrapper<Payment>().eq(Payment::getPayNo, payNo));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean handleCallback(String payType, String payNo, String transactionId, String rawBody) {
        if (payNo == null || transactionId == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "回调缺少 payNo 或 transactionId");
        }

        CallbackLog callbackLog = new CallbackLog();
        callbackLog.setPayType(payType);
        callbackLog.setTransactionId(transactionId);
        callbackLog.setPayNo(payNo);
        callbackLog.setRawBody(rawBody);
        callbackLog.setProcessStatus(0);
        try {
            callbackLogMapper.insert(callbackLog);
        } catch (DuplicateKeyException e) {
            // 唯一索引挡住重复回调，直接返回，不再重复推进订单
            log.info("重复支付回调已忽略 payType={} transactionId={}", payType, transactionId);
            return false;
        }

        Payment payment = findByNo(payNo);
        if (payment == null) {
            markCallbackFailed(callbackLog.getId(), "支付单不存在 payNo=" + payNo);
            throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在，payNo=" + payNo);
        }

        int affected = getBaseMapper().markSuccess(payment.getId(), transactionId, LocalDateTime.now());
        if (affected == 0) {
            // 支付单已被其他回调处理（并发或重复），视为幂等命中
            markCallbackProcessed(callbackLog.getId());
            log.info("支付单已处理，跳过 payNo={} status={}", payNo, payment.getStatus());
            return false;
        }

        // 推进订单状态；订单已支付时 markPaid 返回 false，不视为错误
        orderService.markPaid(payment.getOrderId(), payment.getAmount(), payment.getPayType());
        markCallbackProcessed(callbackLog.getId());
        return true;
    }

    private void markCallbackProcessed(Long id) {
        CallbackLog update = new CallbackLog();
        update.setId(id);
        update.setProcessStatus(1);
        callbackLogMapper.updateById(update);
    }

    private void markCallbackFailed(Long id, String errorMsg) {
        CallbackLog update = new CallbackLog();
        update.setId(id);
        update.setProcessStatus(2);
        update.setErrorMsg(errorMsg.length() > 500 ? errorMsg.substring(0, 500) : errorMsg);
        callbackLogMapper.updateById(update);
    }

    private String generatePayNo() {
        return "MP" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
