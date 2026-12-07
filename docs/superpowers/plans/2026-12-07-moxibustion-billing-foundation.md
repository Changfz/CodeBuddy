# 艾灸养生店收费系统 · 基础工程与登录 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建可运行、可测试的模块化单体底座，完成 MySQL 表结构、通用响应、PC 后台账号密码登录与 JWT、微信小程序 openid 登录与手机号绑定。

**Architecture:** 一个 Maven 父工程下拆出 common、system、member、account、order、pay、marketing、appointment、goods、admin-api、app-api 共 11 个模块；admin-api 与 app-api 是可启动的 Spring Boot 应用，其余模块为业务依赖库。所有模块同机部署，业务表按 spec 带 store_id 和 version。

**Tech Stack:** Java 17、Spring Boot 3.2.5、Spring Security、MyBatis-Plus 3.5.5、MySQL 8.0、jjwt 0.12.5、Lombok、Maven。

---

## File Structure

```
/Users/one/CodeBuddy/Claw/
├── pom.xml
├── db/schema.sql
├── moxi-common/
│   ├── pom.xml
│   └── src/main/java/com/moxi/common/
│       ├── Result.java
│       ├── ErrorCode.java
│       ├── BusinessException.java
│       └── GlobalExceptionHandler.java
├── moxi-system/
│   ├── pom.xml
│   └── src/main/java/com/moxi/system/
│       ├── entity/SysUser.java
│       ├── mapper/SysUserMapper.java
│       ├── service/SysUserService.java
│       └── service/impl/SysUserServiceImpl.java
├── moxi-member/
│   ├── pom.xml
│   └── src/main/java/com/moxi/member/
│       ├── entity/Member.java
│       ├── mapper/MemberMapper.java
│       ├── service/MemberService.java
│       └── service/impl/MemberServiceImpl.java
│       └── src/test/java/com/moxi/member/service/MemberServiceTest.java
├── moxi-account/pom.xml
├── moxi-order/pom.xml
├── moxi-pay/pom.xml
├── moxi-marketing/pom.xml
├── moxi-appointment/pom.xml
├── moxi-goods/pom.xml
├── moxi-admin-api/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/moxi/admin/AdminApplication.java
│       ├── java/com/moxi/admin/config/SecurityConfig.java
│       ├── java/com/moxi/admin/security/JwtAuthenticationFilter.java
│       ├── java/com/moxi/admin/security/JwtUtil.java
│       ├── java/com/moxi/admin/controller/AuthController.java
│       ├── java/com/moxi/admin/dto/LoginRequest.java
│       └── resources/application.yml
│       └── test/java/com/moxi/admin/controller/AuthControllerTest.java
└── moxi-app-api/
    ├── pom.xml
    └── src/main/
        ├── java/com/moxi/app/AppApplication.java
        ├── java/com/moxi/app/config/AppSecurityConfig.java
        ├── java/com/moxi/app/security/AppJwtUtil.java
        ├── java/com/moxi/app/client/WeChatClient.java
        ├── java/com/moxi/app/controller/AppAuthController.java
        ├── java/com/moxi/app/dto/WxLoginRequest.java
        ├── java/com/moxi/app/dto/BindPhoneRequest.java
        └── resources/application.yml
        └── test/java/com/moxi/app/controller/AppAuthControllerTest.java
```

---

### Task 1: Maven 父工程与模块骨架

**Files:**
- Create: `pom.xml`
- Create: `moxi-common/pom.xml`, `moxi-system/pom.xml`, `moxi-member/pom.xml`, `moxi-account/pom.xml`, `moxi-order/pom.xml`, `moxi-pay/pom.xml`, `moxi-marketing/pom.xml`, `moxi-appointment/pom.xml`, `moxi-goods/pom.xml`, `moxi-admin-api/pom.xml`, `moxi-app-api/pom.xml`

- [ ] **Step 1: 写父 pom**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.2.5</version>
        <relativePath/>
    </parent>
    <groupId>com.moxi</groupId>
    <artifactId>moxi-billing</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <packaging>pom</packaging>
    <modules>
        <module>moxi-common</module>
        <module>moxi-system</module>
        <module>moxi-member</module>
        <module>moxi-account</module>
        <module>moxi-order</module>
        <module>moxi-pay</module>
        <module>moxi-marketing</module>
        <module>moxi-appointment</module>
        <module>moxi-goods</module>
        <module>moxi-admin-api</module>
        <module>moxi-app-api</module>
    </modules>
    <properties>
        <java.version>17</java.version>
        <mybatis-plus.version>3.5.5</mybatis-plus.version>
        <jjwt.version>0.12.5</jjwt.version>
    </properties>
    <dependencies>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>com.baomidou</groupId>
                <artifactId>mybatis-plus-boot-starter</artifactId>
                <version>${mybatis-plus.version}</version>
            </dependency>
            <dependency>
                <groupId>io.jsonwebtoken</groupId>
                <artifactId>jjwt-api</artifactId>
                <version>${jjwt.version}</version>
            </dependency>
            <dependency>
                <groupId>io.jsonwebtoken</groupId>
                <artifactId>jjwt-impl</artifactId>
                <version>${jjwt.version}</version>
                <scope>runtime</scope>
            </dependency>
            <dependency>
                <groupId>io.jsonwebtoken</groupId>
                <artifactId>jjwt-jackson</artifactId>
                <version>${jjwt.version}</version>
                <scope>runtime</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>
</project>
```

- [ ] **Step 2: 写 common 模块 pom**

`moxi-common/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-common</artifactId>
    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 3: 写 system 与 member 模块 pom**

`moxi-system/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-system</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-boot-starter</artifactId>
        </dependency>
    </dependencies>
</project>
```

`moxi-member/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-member</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-boot-starter</artifactId>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 3b: 写其余六个空业务模块 pom**

`moxi-account/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-account</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

`moxi-order/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-order</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

`moxi-pay/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-pay</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

`moxi-marketing/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-marketing</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

`moxi-appointment/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-appointment</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

`moxi-goods/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-goods</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-common</artifactId>
            <version>${project.version}</version>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 4: 写 admin-api pom**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-admin-api</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-system</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-api</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-impl</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-jackson</artifactId>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 5: 写 app-api pom**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.moxi</groupId>
        <artifactId>moxi-billing</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>moxi-app-api</artifactId>
    <dependencies>
        <dependency>
            <groupId>com.moxi</groupId>
            <artifactId>moxi-member</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-api</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-impl</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-jackson</artifactId>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 6: 验证骨架可构建**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q clean package -DskipTests`
Expected: BUILD SUCCESS，生成 `moxi-admin-api/target/moxi-admin-api-0.0.1-SNAPSHOT.jar` 和 `moxi-app-api/target/moxi-app-api-0.0.1-SNAPSHOT.jar`。

---

### Task 2: 数据库建表脚本

**Files:**
- Create: `db/schema.sql`

- [ ] **Step 1: 写 DDL**

```sql
CREATE DATABASE IF NOT EXISTS moxi_billing DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE moxi_billing;

CREATE TABLE IF NOT EXISTS sys_store (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    real_name VARCHAR(64) NOT NULL,
    role_code VARCHAR(64) NOT NULL,
    status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_role (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(64) NOT NULL,
    role_name VARCHAR(64) NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (role_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user_role (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sys_role_permission (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_id BIGINT NOT NULL,
    permission VARCHAR(128) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mbr_member (
    id BIGINT NOT NULL AUTO_INCREMENT,
    store_id BIGINT NOT NULL DEFAULT 1,
    openid VARCHAR(64) NOT NULL,
    unionid VARCHAR(64) DEFAULT NULL,
    phone VARCHAR(20) DEFAULT NULL,
    level_id BIGINT NOT NULL DEFAULT 0,
    points INT NOT NULL DEFAULT 0,
    balance DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    invite_by BIGINT DEFAULT NULL,
    version INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mbr_member_openid (openid),
    UNIQUE KEY uk_mbr_member_phone (phone)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO sys_store (id, name) VALUES (1, '艾灸养生店');
INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'ADMIN', '总部管理员'), (2, 'STORE_MANAGER', '店长'), (3, 'CASHIER', '收银员'), (4, 'THERAPIST', '技师');
INSERT INTO sys_user (id, store_id, username, password_hash, real_name, role_code) VALUES (1, 1, 'admin', '{noop}admin123', '店长', 'ADMIN');
INSERT INTO sys_user_role (user_id, role_id) VALUES (1, 1);
```

- [ ] **Step 2: 执行建表**

Run: `mysql -u root -p < /Users/one/CodeBuddy/Claw/db/schema.sql`
Expected: 无错误输出；再次执行仍无错误（全部使用 IF NOT EXISTS，INSERT 重复会报错，第二次执行前先删除库或不重复执行 INSERT）。

- [ ] **Step 3: 验证表结构**

Run: `mysql -u root -p -e "USE moxi_billing; SHOW TABLES;"`
Expected: 输出 sys_store、sys_user、sys_role、sys_user_role、sys_role_permission、mbr_member。

---

### Task 3: common 模块通用响应与异常处理

**Files:**
- Create: `moxi-common/src/main/java/com/moxi/common/Result.java`
- Create: `moxi-common/src/main/java/com/moxi/common/ErrorCode.java`
- Create: `moxi-common/src/main/java/com/moxi/common/BusinessException.java`
- Create: `moxi-common/src/main/java/com/moxi/common/GlobalExceptionHandler.java`

- [ ] **Step 1: 写 Result**

```java
package com.moxi.common;

import lombok.Data;

import java.io.Serializable;

@Data
public class Result<T> implements Serializable {
    private int code;
    private String message;
    private T data;

    public static <T> Result<T> ok(T data) {
        Result<T> r = new Result<>();
        r.setCode(0);
        r.setMessage("success");
        r.setData(data);
        return r;
    }

    public static <T> Result<T> fail(int code, String message) {
        Result<T> r = new Result<>();
        r.setCode(code);
        r.setMessage(message);
        return r;
    }
}
```

- [ ] **Step 2: 写 ErrorCode**

```java
package com.moxi.common;

public enum ErrorCode {
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限"),
    PARAM_ERROR(400, "参数错误"),
    NOT_FOUND(404, "资源不存在"),
    PHONE_EXISTS(1001, "手机号已绑定其他会员"),
    WECHAT_ERROR(1002, "微信登录失败"),
    INTERNAL(500, "系统错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
```

- [ ] **Step 3: 写 BusinessException**

```java
package com.moxi.common;

public class BusinessException extends RuntimeException {
    private final int code;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }

    public int getCode() {
        return code;
    }
}
```

- [ ] **Step 4: 写全局异常处理**

```java
package com.moxi.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public Result<Void> handleBusiness(BusinessException e) {
        return Result.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(BindException.class)
    public Result<Void> handleBind(BindException e) {
        return Result.fail(ErrorCode.PARAM_ERROR.getCode(), ErrorCode.PARAM_ERROR.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        log.error("unhandled exception", e);
        return Result.fail(ErrorCode.INTERNAL.getCode(), ErrorCode.INTERNAL.getMessage());
    }
}
```

- [ ] **Step 5: 编译验证**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q -pl moxi-common -am compile`
Expected: BUILD SUCCESS。

---

### Task 4: system 模块账号查询服务

**Files:**
- Create: `moxi-system/src/main/java/com/moxi/system/entity/SysUser.java`
- Create: `moxi-system/src/main/java/com/moxi/system/mapper/SysUserMapper.java`
- Create: `moxi-system/src/main/java/com/moxi/system/service/SysUserService.java`
- Create: `moxi-system/src/main/java/com/moxi/system/service/impl/SysUserServiceImpl.java`

- [ ] **Step 1: 写实体**

```java
package com.moxi.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_user")
public class SysUser {
    private Long id;
    private Long storeId;
    private String username;
    private String passwordHash;
    private String realName;
    private String roleCode;
    private Integer status;
    private Integer deleted;
}
```

- [ ] **Step 2: 写 Mapper**

```java
package com.moxi.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.system.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
```

- [ ] **Step 3: 写服务接口与实现**

`SysUserService.java`：

```java
package com.moxi.system.service;

import org.springframework.security.core.userdetails.UserDetailsService;

public interface SysUserService extends UserDetailsService {
}
```

`SysUserServiceImpl.java`：

```java
package com.moxi.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.system.entity.SysUser;
import com.moxi.system.mapper.SysUserMapper;
import com.moxi.system.service.SysUserService;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collections;

@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser>
        implements SysUserService {

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = this.getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .eq(SysUser::getStatus, 1)
                .eq(SysUser::getDeleted, 0));
        if (user == null) {
            throw new UsernameNotFoundException("user not found");
        }
        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .authorities(Collections.singletonList(
                        new SimpleGrantedAuthority("ROLE_" + user.getRoleCode())))
                .build();
    }
}
```

- [ ] **Step 4: 编译验证**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q -pl moxi-system -am compile`
Expected: BUILD SUCCESS。

---

### Task 5: member 模块会员服务与乐观锁扣余额

**Files:**
- Create: `moxi-member/src/main/java/com/moxi/member/entity/Member.java`
- Create: `moxi-member/src/main/java/com/moxi/member/mapper/MemberMapper.java`
- Create: `moxi-member/src/main/java/com/moxi/member/service/MemberService.java`
- Create: `moxi-member/src/main/java/com/moxi/member/service/impl/MemberServiceImpl.java`
- Test: `moxi-member/src/test/java/com/moxi/member/service/MemberServiceTest.java`

- [ ] **Step 1: 写实体、Mapper、服务接口**

`Member.java`：

```java
package com.moxi.member.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("mbr_member")
public class Member {
    private Long id;
    private Long storeId;
    private String openid;
    private String unionid;
    private String phone;
    private Long levelId;
    private Integer points;
    private BigDecimal balance;
    private Long inviteBy;
    private Integer version;
}
```

`MemberMapper.java`：

```java
package com.moxi.member.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.member.entity.Member;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MemberMapper extends BaseMapper<Member> {
}
```

`MemberService.java`：

```java
package com.moxi.member.service;

import com.moxi.member.entity.Member;

import java.math.BigDecimal;

public interface MemberService {
    Member findByOpenid(String openid);

    Member create(String openid);

    boolean bindPhone(Long memberId, String phone);

    boolean deductBalance(Long memberId, BigDecimal amount);
}
```

- [ ] **Step 2: 写服务实现**

```java
package com.moxi.member.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.MemberService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class MemberServiceImpl extends ServiceImpl<MemberMapper, Member> implements MemberService {

    @Override
    public Member findByOpenid(String openid) {
        return this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getOpenid, openid));
    }

    @Override
    public Member create(String openid) {
        Member member = new Member();
        member.setOpenid(openid);
        member.setStoreId(1L);
        member.setLevelId(0L);
        member.setPoints(0);
        member.setBalance(BigDecimal.ZERO);
        member.setVersion(0);
        this.save(member);
        return member;
    }

    @Override
    public boolean bindPhone(Long memberId, String phone) {
        Member exists = this.getOne(new LambdaQueryWrapper<Member>().eq(Member::getPhone, phone));
        if (exists != null && !exists.getId().equals(memberId)) {
            throw new BusinessException(ErrorCode.PHONE_EXISTS);
        }
        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId)
                .eq(Member::getVersion, 0)
                .set(Member::getPhone, phone)
                .set(Member::getVersion, 1);
        boolean updated = this.update(wrapper);
        if (!updated) {
            throw new BusinessException(ErrorCode.INTERNAL, "该会员已绑定手机号");
        }
        return true;
    }

    @Override
    public boolean deductBalance(Long memberId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR);
        }
        LambdaUpdateWrapper<Member> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Member::getId, memberId)
                .ge(Member::getBalance, amount)
                .setSql("balance = balance - " + amount.toPlainString())
                .setSql("version = version + 1");
        return this.update(wrapper);
    }
}
```

注意：`bindPhone` 假设新会员 version 为 0；若已绑定过手机号，version 已为 1，更新失败并抛业务异常，符合预期。

- [ ] **Step 3: 写失败测试**

`MemberServiceTest.java`：

```java
package com.moxi.member.service;

import com.moxi.common.BusinessException;
import com.moxi.member.entity.Member;
import com.moxi.member.mapper.MemberMapper;
import com.moxi.member.service.impl.MemberServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {
    @Mock
    private MemberMapper mapper;
    @InjectMocks
    private MemberServiceImpl service;

    @Test
    void deductBalanceRejectsNonPositiveAmount() {
        assertThrows(BusinessException.class,
                () -> service.deductBalance(1L, BigDecimal.ZERO));
        verify(mapper, never()).update(any());
    }

    @Test
    void createSetsDefaults() {
        when(mapper.insert(any(Member.class))).thenReturn(1);
        Member member = service.create("openid-1");
        assertEquals("openid-1", member.getOpenid());
        assertEquals(1L, member.getStoreId());
        assertEquals(BigDecimal.ZERO, member.getBalance());
        assertEquals(0, member.getVersion());
    }
}
```

- [ ] **Step 4: 运行单元测试**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q -pl moxi-member -am test -Dtest=MemberServiceTest -DfailIfNoTests=false`
Expected: Tests run: 2, Failures: 0, Errors: 0。

---

### Task 6: admin-api 账号密码登录与 JWT

**Files:**
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/AdminApplication.java`
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/security/JwtUtil.java`
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/security/JwtAuthenticationFilter.java`
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/config/SecurityConfig.java`
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/dto/LoginRequest.java`
- Create: `moxi-admin-api/src/main/java/com/moxi/admin/controller/AuthController.java`
- Create: `moxi-admin-api/src/main/resources/application.yml`
- Test: `moxi-admin-api/src/test/java/com/moxi/admin/controller/AuthControllerTest.java`

- [ ] **Step 1: 启动类与配置**

`AdminApplication.java`：

```java
package com.moxi.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.moxi")
@MapperScan("com.moxi.system.mapper")
public class AdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
```

`application.yml`：

```yaml
server:
  port: 8081
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/moxi_billing?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
    username: root
    password: root
    driver-class-name: com.mysql.cj.jdbc.Driver
jwt:
  secret: moxi-billing-local-development-secret-key-please-change-in-production
  expiration-ms: 7200000
mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true
```

- [ ] **Step 2: 写 JwtUtil**

```java
package com.moxi.admin.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
public class JwtUtil {
    private final SecretKey key;
    private final long expirationMs;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generate(String username) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(username)
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }

    public String parse(String token) {
        return Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload().getSubject();
    }
}
```

- [ ] **Step 3: 写 JWT 过滤器**

```java
package com.moxi.admin.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;

    public JwtAuthenticationFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                String username = jwtUtil.parse(token);
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(username, null, Collections.emptyList());
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
```

- [ ] **Step 4: 写安全配置**

```java
package com.moxi.admin.config;

import com.moxi.admin.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/admin/auth/login").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
```

- [ ] **Step 5: 写登录接口**

`LoginRequest.java`：

```java
package com.moxi.admin.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {
    @NotBlank
    private String username;
    @NotBlank
    private String password;
}
```

`AuthController.java`：

```java
package com.moxi.admin.controller;

import com.moxi.admin.dto.LoginRequest;
import com.moxi.admin.security.JwtUtil;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/admin/auth")
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;

    public AuthController(AuthenticationManager authenticationManager, JwtUtil jwtUtil) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
    }

    @PostMapping("/login")
    public Result<Map<String, String>> login(@Valid @RequestBody LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
        } catch (AuthenticationException e) {
            return Result.fail(ErrorCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        String token = jwtUtil.generate(request.getUsername());
        Map<String, String> data = new HashMap<>();
        data.put("token", token);
        return Result.ok(data);
    }
}
```

- [ ] **Step 6: 写控制器测试**

```java
package com.moxi.admin.controller;

import com.moxi.admin.security.JwtUtil;
import com.moxi.common.Result;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    @Test
    void loginReturnsFailureWhenAuthenticationFails() {
        AuthenticationManager manager = mock(AuthenticationManager.class);
        when(manager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("bad"));
        JwtUtil jwtUtil = mock(JwtUtil.class);
        AuthController controller = new AuthController(manager, jwtUtil);
        LoginRequest request = new LoginRequest();
        request.setUsername("admin");
        request.setPassword("wrong");
        Result<?> result = controller.login(request);
        assertEquals(401, result.getCode());
        verify(jwtUtil, never()).generate(any());
    }
}
```

- [ ] **Step 7: 运行测试**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q -pl moxi-admin-api -am test -DfailIfNoTests=false`
Expected: BUILD SUCCESS，AuthControllerTest 通过。

---

### Task 7: app-api 小程序登录与手机号绑定

**Files:**
- Create: `moxi-app-api/src/main/java/com/moxi/app/AppApplication.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/config/AppSecurityConfig.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/security/AppJwtUtil.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/client/WeChatClient.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/controller/AppAuthController.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/dto/WxLoginRequest.java`
- Create: `moxi-app-api/src/main/java/com/moxi/app/dto/BindPhoneRequest.java`
- Create: `moxi-app-api/src/main/resources/application.yml`
- Test: `moxi-app-api/src/test/java/com/moxi/app/controller/AppAuthControllerTest.java`

- [ ] **Step 1: 启动类与安全配置**

`AppApplication.java`：

```java
package com.moxi.app;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.moxi")
@MapperScan("com.moxi.member.mapper")
public class AppApplication {
    public static void main(String[] args) {
        SpringApplication.run(AppApplication.class, args);
    }
}
```

`AppSecurityConfig.java`：

```java
package com.moxi.app.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class AppSecurityConfig {
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/app/auth/login").permitAll()
                        .anyRequest().permitAll());
        return http.build();
    }
}
```

说明：本切片先放行绑定手机号接口，以 memberId 作为用户标识；正式授权校验在后续切片接入 JWT 过滤器，与后台保持一致。`AppJwtUtil` 已在结构中存在，本切片生成 token 返回给小程序供后续使用。

- [ ] **Step 2: 写 AppJwtUtil**

```java
package com.moxi.app.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
public class AppJwtUtil {
    private final SecretKey key;
    private final long expirationMs;

    public AppJwtUtil(@Value("${jwt.secret}") String secret,
                      @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generate(Long memberId) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(String.valueOf(memberId))
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }
}
```

- [ ] **Step 3: 写微信客户端接口与实现**

```java
package com.moxi.app.client;

public interface WeChatClient {
    String getOpenid(String code);
}
```

```java
package com.moxi.app.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class WeChatClientImpl implements WeChatClient {
    private final String appid;
    private final String secret;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WeChatClientImpl(@Value("${wechat.appid}") String appid,
                            @Value("${wechat.secret}") String secret) {
        this.appid = appid;
        this.secret = secret;
    }

    @Override
    public String getOpenid(String code) {
        String url = UriComponentsBuilder
                .fromHttpUrl("https://api.weixin.qq.com/sns/jscode2session")
                .queryParam("appid", appid)
                .queryParam("secret", secret)
                .queryParam("js_code", code)
                .queryParam("grant_type", "authorization_code")
                .toUriString();
        String body = restTemplate.getForObject(url, String.class);
        if (body == null) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode openid = root.get("openid");
            return openid == null ? null : openid.asText();
        } catch (Exception e) {
            return null;
        }
    }
}
```

- [ ] **Step 4: 写 DTO 与控制器**

`WxLoginRequest.java`：

```java
package com.moxi.app.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class WxLoginRequest {
    @NotBlank
    private String code;
}
```

`BindPhoneRequest.java`：

```java
package com.moxi.app.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class BindPhoneRequest {
    @NotBlank
    private String phone;
}
```

`AppAuthController.java`：

```java
package com.moxi.app.controller;

import com.moxi.app.client.WeChatClient;
import com.moxi.app.dto.BindPhoneRequest;
import com.moxi.app.dto.WxLoginRequest;
import com.moxi.app.security.AppJwtUtil;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/app/auth")
public class AppAuthController {
    private final WeChatClient weChatClient;
    private final MemberService memberService;
    private final AppJwtUtil jwtUtil;

    public AppAuthController(WeChatClient weChatClient, MemberService memberService, AppJwtUtil jwtUtil) {
        this.weChatClient = weChatClient;
        this.memberService = memberService;
        this.jwtUtil = jwtUtil;
    }

    @PostMapping("/login")
    public Result<Map<String, String>> login(@Valid @RequestBody WxLoginRequest request) {
        String openid = weChatClient.getOpenid(request.getCode());
        if (openid == null) {
            throw new BusinessException(ErrorCode.WECHAT_ERROR);
        }
        Member member = memberService.findByOpenid(openid);
        if (member == null) {
            member = memberService.create(openid);
        }
        String token = jwtUtil.generate(member.getId());
        Map<String, String> data = new HashMap<>();
        data.put("token", token);
        data.put("memberId", String.valueOf(member.getId()));
        return Result.ok(data);
    }

    @PostMapping("/{memberId}/bindPhone")
    public Result<Void> bindPhone(@PathVariable Long memberId,
                                  @Valid @RequestBody BindPhoneRequest request) {
        memberService.bindPhone(memberId, request.getPhone());
        return Result.ok(null);
    }
}
```

- [ ] **Step 5: 写测试**

```java
package com.moxi.app.controller;

import com.moxi.app.client.WeChatClient;
import com.moxi.app.dto.BindPhoneRequest;
import com.moxi.app.dto.WxLoginRequest;
import com.moxi.app.security.AppJwtUtil;
import com.moxi.common.BusinessException;
import com.moxi.common.Result;
import com.moxi.member.entity.Member;
import com.moxi.member.service.MemberService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AppAuthControllerTest {
    @Test
    void loginRejectsInvalidWeChatCode() {
        WeChatClient client = mock(WeChatClient.class);
        MemberService memberService = mock(MemberService.class);
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        WxLoginRequest request = new WxLoginRequest();
        request.setCode("invalid");
        assertThrows(BusinessException.class, () -> controller.login(request));
        verify(memberService, never()).create(anyString());
    }

    @Test
    void loginCreatesMemberForNewOpenid() {
        WeChatClient client = mock(WeChatClient.class);
        when(client.getOpenid("code-1")).thenReturn("openid-1");
        MemberService memberService = mock(MemberService.class);
        when(memberService.findByOpenid("openid-1")).thenReturn(null);
        Member member = new Member();
        member.setId(9L);
        when(memberService.create("openid-1")).thenReturn(member);
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        when(jwtUtil.generate(9L)).thenReturn("token-9");
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        WxLoginRequest request = new WxLoginRequest();
        request.setCode("code-1");
        Result<?> result = controller.login(request);
        assertEquals(0, result.getCode());
        assertEquals("9", ((java.util.Map<?, ?>) result.getData()).get("memberId"));
    }

    @Test
    void bindPhonePropagatesBusinessError() {
        WeChatClient client = mock(WeChatClient.class);
        MemberService memberService = mock(MemberService.class);
        doThrow(new BusinessException(com.moxi.common.ErrorCode.PHONE_EXISTS))
                .when(memberService).bindPhone(anyLong(), anyString());
        AppJwtUtil jwtUtil = mock(AppJwtUtil.class);
        AppAuthController controller = new AppAuthController(client, memberService, jwtUtil);
        BindPhoneRequest request = new BindPhoneRequest();
        request.setPhone("13800000000");
        assertThrows(BusinessException.class, () -> controller.bindPhone(1L, request));
    }
}
```

- [ ] **Step 6: 写 app 配置**

`moxi-app-api/src/main/resources/application.yml`：

```yaml
server:
  port: 8082
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/moxi_billing?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai
    username: root
    password: root
    driver-class-name: com.mysql.cj.jdbc.Driver
wechat:
  appid: your-mini-program-appid
  secret: your-mini-program-secret
jwt:
  secret: moxi-billing-local-development-secret-key-please-change-in-production
  expiration-ms: 7200000
mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true
```

- [ ] **Step 7: 运行测试**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q -pl moxi-app-api -am test -DfailIfNoTests=false`
Expected: BUILD SUCCESS，AppAuthControllerTest 3 个测试通过。

---

### Task 8: 启动验证与交付说明

**Files:**
- Create: `README.md`

- [ ] **Step 1: 写 README**

```markdown
# 艾灸养生店收费系统

## 准备

- JDK 17
- Maven 3.9+
- MySQL 8.0，账号 root/root（或按实际情况修改 application.yml）
- 执行 `mysql -u root -p < db/schema.sql` 建库建表

## 构建与测试

`mvn clean test`

## 启动后台服务

`mvn -pl moxi-admin-api -am spring-boot:run`
端口 8081。

## 启动小程序服务

`mvn -pl moxi-app-api -am spring-boot:run`
端口 8082。

## 当前切片接口

- POST http://localhost:8081/admin/auth/login  请求体 {"username":"admin","password":"admin123"}，返回 token
- POST http://localhost:8082/app/auth/login    请求体 {"code":"微信登录code"}，返回 token 和 memberId
- POST http://localhost:8082/app/auth/{memberId}/bindPhone  请求体 {"phone":"13800138000"}
```

- [ ] **Step 2: 全量测试**

Run: `cd /Users/one/CodeBuddy/Claw && mvn -q clean test`
Expected: BUILD SUCCESS，所有测试通过。

- [ ] **Step 3: 启动并验证后台登录**

Run: `mvn -q -pl moxi-admin-api -am spring-boot:run`，另开终端执行：
`curl -s -X POST http://localhost:8081/admin/auth/login -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}'`
Expected: 返回 `{"code":0,"message":"success","data":{"token":"..."}}`。

- [ ] **Step 4: 提交**

```bash
cd /Users/one/CodeBuddy/Claw
git init
git add pom.xml db README.md moxi-common moxi-system moxi-member moxi-account moxi-order moxi-pay moxi-marketing moxi-appointment moxi-goods moxi-admin-api moxi-app-api
git commit -m "feat: foundation modules, login and database schema"
```

`git init` 仅在目录尚未初始化 Git 仓库时需要；已初始化时跳过该行。

---

## Self-Review

- 覆盖 spec：本计划对应一期切片的数据库底座、通用响应、后台账号密码登录与 JWT、小程序登录与手机号绑定；支付、预约、卡项、商品等业务在后续切片计划中实现。
- 占位符扫描：无 TBD/TODO；每个代码步骤均给出完整文件代码或完整替换片段。
- 类型一致性：`JwtUtil.generate(String)` 用于后台，`AppJwtUtil.generate(Long)` 用于小程序；`MemberService` 接口与实现方法签名一致；`Result.ok/fail` 返回类型在两处控制器使用一致。
