package com.moxi.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.dto.StaffRequest;
import com.moxi.system.entity.SysRole;
import com.moxi.system.entity.SysUser;
import com.moxi.system.mapper.SysRoleMapper;
import com.moxi.system.mapper.SysUserMapper;
import com.moxi.system.service.SysUserService;
import com.moxi.system.support.ImageFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;

/**
 * 员工账号：登录认证、资料维护、密码重置、启停与头像。
 */
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser>
        implements SysUserService {

    private static final Logger log = LoggerFactory.getLogger(SysUserServiceImpl.class);
    private static final Long DEFAULT_STORE = 1L;
    private static final int MIN_PASSWORD = 6;
    private static final int MAX_PASSWORD = 32;
    /** 头像单独一个目录，和门店收款码分开放。 */
    private static final String AVATAR_SUB_DIR = "avatar";

    /**
     * 自己 new 一个编码器，不从 Spring 取 bean。
     *
     * <p>moxi-system 同时被 admin-api 和小程序端引用，而小程序端没有 PasswordEncoder bean；
     * 依赖注入会让那边启动就失败。DelegatingPasswordEncoder 也正好兼容库里已有的
     * {@code {noop}admin123} 老数据：校验按前缀走，新密码则用 bcrypt 存。
     */
    private final PasswordEncoder passwordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    private final SysRoleMapper sysRoleMapper;
    private final UploadProperties uploadProperties;

    public SysUserServiceImpl(SysRoleMapper sysRoleMapper, UploadProperties uploadProperties) {
        this.sysRoleMapper = sysRoleMapper;
        this.uploadProperties = uploadProperties;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = this.getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .eq(SysUser::getStatus, 1)
                .eq(SysUser::getDeleted, 0));
        if (user == null) {
            log.warn("登录失败：账号不存在或已停用 username={}", username);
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

    @Override
    public SysUser findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username.trim())
                .eq(SysUser::getDeleted, 0));
    }

    @Override
    public List<SysUser> listStaff(Long storeId, String keyword, String roleCode, Integer status) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getDeleted, 0)
                .eq(storeId != null, SysUser::getStoreId, storeId)
                .eq(roleCode != null && !roleCode.isBlank(), SysUser::getRoleCode, roleCode)
                .eq(status != null, SysUser::getStatus, status);
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            // 账号和姓名都试一下，收银员记得住名字、店长记得住账号，两种都得能搜到
            q.and(w -> w.like(SysUser::getUsername, k).or().like(SysUser::getRealName, k));
        }
        return this.list(q.orderByAsc(SysUser::getId));
    }

    @Override
    public List<SysRole> listRoles() {
        return sysRoleMapper.selectList(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getDeleted, 0)
                .orderByAsc(SysRole::getId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser createStaff(StaffRequest request) {
        String username = trim(request.getUsername());
        String realName = trim(request.getRealName());
        String roleCode = trim(request.getRoleCode());
        if (username.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写登录账号");
        }
        if (realName.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写员工姓名");
        }
        requireRole(roleCode);
        checkPassword(request.getPassword());

        Long dup = this.count(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (dup != null && dup > 0) {
            log.warn("员工保存被拒：账号重复 username={}", username);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "账号「" + username + "」已被占用，请换一个");
        }

        SysUser user = new SysUser();
        user.setStoreId(request.getStoreId() == null ? DEFAULT_STORE : request.getStoreId());
        user.setUsername(username);
        user.setRealName(realName);
        user.setRoleCode(roleCode);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        user.setDeleted(0);
        this.save(user);
        log.info("员工创建成功 id={} username={} role={} store={}",
                user.getId(), user.getUsername(), user.getRoleCode(), user.getStoreId());
        return user;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser updateStaff(Long id, StaffRequest request) {
        SysUser exist = requireStaff(id);
        String username = trim(request.getUsername());
        String realName = trim(request.getRealName());
        String roleCode = trim(request.getRoleCode());
        if (username.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写登录账号");
        }
        if (realName.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写员工姓名");
        }
        requireRole(roleCode);
        // 店长账号是唯一的兜底入口：被降级成技师就没人能再改回来了
        if ("admin".equals(exist.getUsername()) && !"ADMIN".equals(roleCode)) {
            log.warn("修改员工被拒：不能修改店长账号 admin 的角色");
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能修改店长账号 admin 的角色");
        }

        Long dup = this.count(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .ne(SysUser::getId, id));
        if (dup != null && dup > 0) {
            log.warn("员工修改被拒：账号重复 username={} id={}", username, id);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "账号「" + username + "」已被占用，请换一个");
        }

        exist.setUsername(username);
        exist.setRealName(realName);
        exist.setRoleCode(roleCode);
        if (request.getStatus() != null) {
            exist.setStatus(request.getStatus());
        }
        // 密码留空＝不改。空串当没填，否则一次手滑就把密码清成空的
        String password = trim(request.getPassword());
        if (!password.isEmpty()) {
            checkPassword(password);
            exist.setPasswordHash(passwordEncoder.encode(password));
        }
        this.updateById(exist);
        log.info("员工资料修改成功 id={} username={} role={} status={}",
                exist.getId(), exist.getUsername(), exist.getRoleCode(), exist.getStatus());
        return exist;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser resetPassword(Long id, String rawPassword) {
        SysUser exist = requireStaff(id);
        checkPassword(rawPassword);
        exist.setPasswordHash(passwordEncoder.encode(rawPassword));
        this.updateById(exist);
        log.info("员工密码重置成功 id={} username={}", exist.getId(), exist.getUsername());
        return exist;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser setStatus(Long id, Integer status) {
        SysUser exist = requireStaff(id);
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "状态只能是启用或停用");
        }
        // 把自己停用就再也登不进来了，这个坑不好自己爬出来
        if (status == 0 && "admin".equals(exist.getUsername())) {
            log.warn("停用员工被拒：不能停用店长账号 admin");
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能停用店长账号 admin");
        }
        exist.setStatus(status);
        this.updateById(exist);
        log.info("员工{} id={} username={}", status == 1 ? "启用" : "停用",
                exist.getId(), exist.getUsername());
        return exist;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteStaff(Long id) {
        SysUser exist = requireStaff(id);
        if ("admin".equals(exist.getUsername())) {
            log.warn("删除员工被拒：不能删除店长账号 admin");
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不能删除店长账号 admin");
        }
        exist.setDeleted(1);
        this.updateById(exist);
        log.info("员工删除成功 id={} username={}", exist.getId(), exist.getUsername());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser saveAvatar(Long userId, MultipartFile file) {
        SysUser user = findById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        String relative = ImageFiles.store(uploadProperties, AVATAR_SUB_DIR, "avatar-" + userId,
                file, "请选择头像图片");
        String old = user.getAvatarPath();
        user.setAvatarPath(relative);
        // 置空语义用显式 set，updateById 会把 null 当「不改」
        this.update(new UpdateWrapper<SysUser>()
                .eq("id", userId)
                .set("avatar_path", relative));
        if (!relative.equals(old)) {
            ImageFiles.deleteQuietly(uploadProperties, old);
        }
        log.info("头像保存成功 userId={} path={}", userId, relative);
        return user;
    }

    @Override
    public AvatarImage readAvatar(Long userId) {
        SysUser user = findById(userId);
        if (user == null) {
            return null;
        }
        ImageFiles.Image image = ImageFiles.read(uploadProperties, user.getAvatarPath());
        return image == null ? null : new AvatarImage(image.bytes(), image.contentType());
    }

    @Override
    public StaffStats stats(Long storeId) {
        long total = countBy(storeId, null, null);
        long active = countBy(storeId, 1, null);
        long disabled = countBy(storeId, 0, null);
        long therapists = countBy(storeId, null, "THERAPIST");
        return new StaffStats(total, active, therapists, disabled);
    }

    private long countBy(Long storeId, Integer status, String roleCode) {
        Long n = this.count(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getDeleted, 0)
                .eq(storeId != null, SysUser::getStoreId, storeId)
                .eq(status != null, SysUser::getStatus, status)
                .eq(roleCode != null, SysUser::getRoleCode, roleCode));
        return n == null ? 0 : n;
    }

    private SysUser requireStaff(Long id) {
        SysUser user = findById(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "员工不存在");
        }
        return user;
    }

    private void requireRole(String roleCode) {
        if (roleCode == null || roleCode.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择角色");
        }
        Long n = sysRoleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, roleCode)
                .eq(SysRole::getDeleted, 0));
        if (n == null || n == 0) {
            log.warn("员工保存被拒：角色不存在 role={}", roleCode);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "角色不存在：" + roleCode);
        }
    }

    private void checkPassword(String raw) {
        String p = trim(raw);
        if (p.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写密码");
        }
        if (p.length() < MIN_PASSWORD || p.length() > MAX_PASSWORD) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "密码长度需在 " + MIN_PASSWORD + " 到 " + MAX_PASSWORD + " 位之间");
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
