package com.moxi.goods.service;

import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.ProjectMaterial;

import java.util.List;

/** 项目服务：查询启用项目及项目配置的物料消耗清单。 */
public interface ProjectService {

    /** 启用中且未删除的项目，按 id 升序。 */
    List<Project> listEnabled();

    /** 按 id 查询未删除的项目，不存在返回 null；不过滤上下架状态。 */
    Project findById(Long id);

    /** 查询项目配置的物料消耗清单。 */
    List<ProjectMaterial> listMaterials(Long projectId);
}
