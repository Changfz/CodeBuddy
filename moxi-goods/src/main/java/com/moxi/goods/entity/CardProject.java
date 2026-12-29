package com.moxi.goods.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 卡可用项目范围。 */
@Data
@TableName("prd_card_project")
public class CardProject {
    private Long id;
    private Long cardId;
    private Long projectId;
    /** 该卡含此项目次数，0 表示不限。 */
    private Integer times;
}
