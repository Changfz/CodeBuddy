package com.moxi.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.InvTransaction;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.InvTransactionMapper;
import com.moxi.goods.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 库存服务实现。
 *
 * <p>改库存与写流水在同一事务内完成，任一步失败整体回滚；扣减通过带余量条件的
 * 更新语句保证并发下不会超卖。
 */
@Service
public class StockServiceImpl implements StockService {

    private static final Logger log = LoggerFactory.getLogger(StockServiceImpl.class);

    private final InvStockMapper invStockMapper;
    private final InvTransactionMapper invTransactionMapper;

    public StockServiceImpl(InvStockMapper invStockMapper,
                            InvTransactionMapper invTransactionMapper) {
        this.invStockMapper = invStockMapper;
        this.invTransactionMapper = invTransactionMapper;
    }

    @Override
    public BigDecimal availableQuantity(Long storeId, Long skuId) {
        InvStock stock = findStock(storeId, skuId);
        return stock == null ? BigDecimal.ZERO : stock.getQuantity();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deduct(Long storeId, Long skuId, BigDecimal quantity,
                       String bizType, String bizNo, String operator, String remark) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("扣减库存失败，扣减数量必须大于 0：storeId={} skuId={} quantity={}",
                    storeId, skuId, quantity);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "扣减数量必须大于 0");
        }
        InvStock stock = findStock(storeId, skuId);
        if (stock == null) {
            log.warn("扣减库存失败，库存记录不存在：storeId={} skuId={}", storeId, skuId);
            throw new BusinessException(ErrorCode.NOT_FOUND, "库存记录不存在，skuId=" + skuId);
        }
        BigDecimal before = stock.getQuantity();

        // 带余量校验的条件更新：并发下只有库存充足的那次能成功，天然防超卖
        int affected = invStockMapper.deductWithGuard(storeId, skuId, quantity);
        if (affected == 0) {
            log.warn("扣减库存失败，库存不足：storeId={} skuId={} 当前可用={} 需要扣减={} bizType={} bizNo={}",
                    storeId, skuId, before.toPlainString(), quantity.toPlainString(), bizType, bizNo);
            throw new BusinessException(ErrorCode.INTERNAL,
                    "库存不足，当前可用 " + before.toPlainString() + "，需要 " + quantity.toPlainString());
        }

        BigDecimal after = before.subtract(quantity);
        writeTransaction(storeId, skuId, bizType, quantity.negate(),
                before, after, bizNo, operator, remark);
        log.info("库存扣减成功：storeId={} skuId={} 扣减={} 变动前={} 变动后={} bizType={} bizNo={} operator={}",
                storeId, skuId, quantity.toPlainString(), before.toPlainString(), after.toPlainString(),
                bizType, bizNo, operator);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void increase(Long storeId, Long skuId, BigDecimal quantity,
                         String bizType, String bizNo, String operator, String remark) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("增加库存失败，入库数量必须大于 0：storeId={} skuId={} quantity={}",
                    storeId, skuId, quantity);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "入库数量必须大于 0");
        }
        InvStock stock = findStock(storeId, skuId);
        if (stock == null) {
            // 首次入库：没有库存记录时新建一条，流水起点按 0 记
            stock = new InvStock();
            stock.setStoreId(storeId);
            stock.setSkuId(skuId);
            stock.setQuantity(quantity);
            stock.setLockedQuantity(BigDecimal.ZERO);
            stock.setVersion(0);
            invStockMapper.insert(stock);
            writeTransaction(storeId, skuId, bizType, quantity,
                    BigDecimal.ZERO, quantity, bizNo, operator, remark);
            log.info("库存入库成功（新建库存记录）：storeId={} skuId={} 入库={} 变动前=0 变动后={} bizType={} bizNo={} operator={}",
                    storeId, skuId, quantity.toPlainString(), quantity.toPlainString(),
                    bizType, bizNo, operator);
            return;
        }

        BigDecimal before = stock.getQuantity();
        BigDecimal after = before.add(quantity);
        InvStock update = new InvStock();
        update.setId(stock.getId());
        update.setQuantity(after);
        update.setVersion(stock.getVersion() + 1);
        invStockMapper.updateById(update);

        writeTransaction(storeId, skuId, bizType, quantity,
                before, after, bizNo, operator, remark);
        log.info("库存入库成功：storeId={} skuId={} 入库={} 变动前={} 变动后={} bizType={} bizNo={} operator={}",
                storeId, skuId, quantity.toPlainString(), before.toPlainString(), after.toPlainString(),
                bizType, bizNo, operator);
    }

    private InvStock findStock(Long storeId, Long skuId) {
        return invStockMapper.selectOne(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getStoreId, storeId)
                .eq(InvStock::getSkuId, skuId));
    }

    private void writeTransaction(Long storeId, Long skuId, String bizType,
                                  BigDecimal changeQty, BigDecimal before, BigDecimal after,
                                  String bizNo, String operator, String remark) {
        InvTransaction tx = new InvTransaction();
        tx.setStoreId(storeId);
        tx.setSkuId(skuId);
        tx.setBizType(bizType);
        tx.setChangeQty(changeQty);
        tx.setBeforeQty(before);
        tx.setAfterQty(after);
        tx.setBizNo(bizNo);
        tx.setOperator(operator);
        tx.setRemark(remark);
        invTransactionMapper.insert(tx);
    }
}
