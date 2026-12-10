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
import java.util.List;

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

    @Override
    public List<SysUser> listTherapists(Long storeId) {
        return this.list(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRoleCode, "THERAPIST")
                .eq(SysUser::getStatus, 1)
                .eq(SysUser::getDeleted, 0)
                .eq(storeId != null, SysUser::getStoreId, storeId)
                .orderByAsc(SysUser::getId));
    }

    @Override
    public SysUser findById(Long id) {
        if (id == null) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getId, id)
                .eq(SysUser::getDeleted, 0));
    }
}
