package com.moxi.account.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 积分流水。 */
@Data
@TableName("mbr_points_log")
public class PointsLog {
    private Long id;
    private Long storeId;
    private Long memberId;
    private Integer changePoints;
    private Integer beforePoints;
    private Integer afterPoints;
    /** CONSUME_GAIN / EXCHANGE / ADJUST / EXPIRE */
    private String bizType;
    private String bizNo;
    private String remark;
    private LocalDateTime createTime;
}
