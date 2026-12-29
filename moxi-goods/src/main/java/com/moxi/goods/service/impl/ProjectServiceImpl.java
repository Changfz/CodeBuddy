package com.moxi.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.ProjectMaterial;
import com.moxi.goods.mapper.ProjectMapper;
import com.moxi.goods.mapper.ProjectMaterialMapper;
import com.moxi.goods.service.ProjectService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 项目查询实现。
 *
 * <p>统一过滤软删除（deleted=0）；启用列表额外限定 status=1。
 */
@Service
public class ProjectServiceImpl extends ServiceImpl<ProjectMapper, Project> implements ProjectService {

    private final ProjectMaterialMapper projectMaterialMapper;

    public ProjectServiceImpl(ProjectMaterialMapper projectMaterialMapper) {
        this.projectMaterialMapper = projectMaterialMapper;
    }

    /** 启用中且未删除的项目，按 id 升序。 */
    @Override
    public List<Project> listEnabled() {
        return this.list(new LambdaQueryWrapper<Project>()
                .eq(Project::getStatus, 1)
                .eq(Project::getDeleted, 0)
                .orderByAsc(Project::getId));
    }

    /** 按 id 查询未删除项目，不过滤上下架状态。 */
    @Override
    public Project findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Project>()
                .eq(Project::getId, id)
                .eq(Project::getDeleted, 0));
    }

    /** 项目配置的物料消耗清单，核销时据此带出默认耗材。 */
    @Override
    public List<ProjectMaterial> listMaterials(Long projectId) {
        return projectMaterialMapper.selectList(
                new LambdaQueryWrapper<ProjectMaterial>()
                        .eq(ProjectMaterial::getProjectId, projectId));
    }
}
