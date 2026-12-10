package com.moxi.system.service;

import com.moxi.system.entity.SysUser;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.List;

public interface SysUserService extends UserDetailsService {

    /** 在岗技师列表，排班与可预约时段都以此为准。 */
    List<SysUser> listTherapists(Long storeId);

    SysUser findById(Long id);
}
