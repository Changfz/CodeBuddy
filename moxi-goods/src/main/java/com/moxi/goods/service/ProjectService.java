package com.moxi.goods.service;

import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.ProjectMaterial;

import java.util.List;

public interface ProjectService {

    List<Project> listEnabled();

    Project findById(Long id);

    /** 查询项目配置的物料消耗清单。 */
    List<ProjectMaterial> listMaterials(Long projectId);
}
