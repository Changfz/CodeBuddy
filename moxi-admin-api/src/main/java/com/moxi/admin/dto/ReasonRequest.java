package com.moxi.admin.dto;

import lombok.Data;

/** 需要说明理由的操作（撤销核销、取消预约等）。 */
@Data
public class ReasonRequest {
    private String reason;
}
