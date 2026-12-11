package com.moxi.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_store")
public class SysStore {
    private Long id;
    private String name;
    private Integer status;

    /**
     * 门店静态收款码图片的相对路径（相对上传根目录），没有上传时为 null。
     *
     * <p>存相对路径而不是完整 URL：换域名、换端口、搬到别的机器，
     * 数据库里的值都不用改，只有对外地址跟着配置走。
     */
    private String payQrPath;

    private Integer deleted;
}
