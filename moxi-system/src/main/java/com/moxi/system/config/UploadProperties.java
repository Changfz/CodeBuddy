package com.moxi.system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 文件上传的落地配置。
 *
 * <p>门店收款码这类图片不进数据库 BLOB：图片走文件系统，库里只留相对路径。
 * 备份数据库时不用连带几百 KB 的二进制，换机器也只搬一个目录。
 */
@Data
@Component
@ConfigurationProperties(prefix = "moxi.upload")
public class UploadProperties {

    /** 上传根目录。相对路径按进程工作目录解析。 */
    private String dir = "data/uploads";
}
