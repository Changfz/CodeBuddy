package com.moxi.account.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 会员积分与等级的直写入口。
 *
 * <p>积分和等级挂在 {@code mbr_member} 上，而这张表的实体在 {@code moxi-member} 模块。
 * 账户模块不能反向依赖会员模块（会员模块将来要用账户模块的卡与流水），
 * 所以这里按 memberId 裸操作表，与 {@code MemberCardMapper} 处理卡表的做法一致。
 */
@Mapper
public interface MemberPointsMapper {

    @Select("SELECT points FROM mbr_member WHERE id = #{memberId} AND deleted = 0")
    Integer selectPoints(@Param("memberId") Long memberId);

    @Select("SELECT level_id FROM mbr_member WHERE id = #{memberId} AND deleted = 0")
    Long selectLevelId(@Param("memberId") Long memberId);

    /**
     * 增减积分：带「不会扣成负数」的条件，影响行数为 0 表示积分不足。
     */
    @Update("UPDATE mbr_member SET points = points + #{delta}, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{memberId} AND deleted = 0 AND points + #{delta} >= 0")
    int addPoints(@Param("memberId") Long memberId, @Param("delta") int delta);

    @Update("UPDATE mbr_member SET level_id = #{levelId}, version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP WHERE id = #{memberId} AND deleted = 0")
    int setLevel(@Param("memberId") Long memberId, @Param("levelId") Long levelId);

    /** 某个等级下挂了多少会员，删等级前要拦。 */
    @Select("SELECT COUNT(*) FROM mbr_member WHERE level_id = #{levelId} AND deleted = 0")
    int countByLevel(@Param("levelId") Long levelId);

    @Select("SELECT COUNT(*) FROM mbr_member WHERE deleted = 0")
    int countMembers();

    @Select("SELECT COALESCE(SUM(points), 0) FROM mbr_member WHERE deleted = 0")
    long sumPoints();
}
