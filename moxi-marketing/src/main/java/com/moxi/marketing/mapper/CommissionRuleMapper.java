package com.moxi.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.marketing.entity.CommissionRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CommissionRuleMapper extends BaseMapper<CommissionRule> {

    /**
     * 命中规则：精确 target 优先于通配（target_id IS NULL），再按 priority 降序。
     * 没有匹配规则时返回 NULL，调用方按「无提成」处理。
     */
    @Select("SELECT * FROM comm_rule "
            + "WHERE store_id = #{storeId} AND status = 1 AND deleted = 0 "
            + "AND (biz_type = #{bizType} OR biz_type = 'ALL') "
            + "AND (target_id = #{targetId} OR target_id IS NULL) "
            + "ORDER BY (target_id IS NOT NULL) DESC, priority DESC, id ASC LIMIT 1")
    CommissionRule matchRule(@Param("storeId") Long storeId,
                             @Param("bizType") String bizType,
                             @Param("targetId") Long targetId);
}
