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

@Service
public class ProjectServiceImpl extends ServiceImpl<ProjectMapper, Project> implements ProjectService {

    private final ProjectMaterialMapper projectMaterialMapper;

    public ProjectServiceImpl(ProjectMaterialMapper projectMaterialMapper) {
        this.projectMaterialMapper = projectMaterialMapper;
    }

    @Override
    public List<Project> listEnabled() {
        return this.list(new LambdaQueryWrapper<Project>()
                .eq(Project::getStatus, 1)
                .eq(Project::getDeleted, 0)
                .orderByAsc(Project::getId));
    }

    @Override
    public Project findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Project>()
                .eq(Project::getId, id)
                .eq(Project::getDeleted, 0));
    }

    @Override
    public List<ProjectMaterial> listMaterials(Long projectId) {
        return projectMaterialMapper.selectList(
                new LambdaQueryWrapper<ProjectMaterial>()
                        .eq(ProjectMaterial::getProjectId, projectId));
    }
}
