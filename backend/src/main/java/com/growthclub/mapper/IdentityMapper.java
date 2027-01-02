package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface IdentityMapper {
  @Select("SELECT id FROM gcw_identity_guard WHERE id=1 FOR UPDATE")
  Integer lockIdentityChanges();

  @Select("SELECT user_id AS userId,contact FROM gcw_profiles WHERE contact IS NOT NULL ORDER BY user_id FOR UPDATE")
  List<Map<String,Object>> lockProfileContacts();

  @Select("SELECT id,contact,status,bound_user_id AS boundUserId FROM gcw_member_invites WHERE contact IS NOT NULL ORDER BY id FOR UPDATE")
  List<Map<String,Object>> lockInviteContacts();

  @Update("UPDATE gcw_profiles SET member_year=#{year},updated_at=NOW(3) WHERE user_id=#{userId} AND role='member' AND status='active' AND (member_year IS NULL OR member_year<>#{year})")
  int rollMembershipYear(@Param("userId") String userId,@Param("year") int year);

  @Update("UPDATE gcw_profiles SET member_year=#{year},updated_at=NOW(3) WHERE role='member' AND status='active' AND (member_year IS NULL OR member_year<>#{year})")
  int rollAllMembershipYears(@Param("year") int year);

  @Update("UPDATE gcw_profiles SET custom_tag=#{tag},updated_at=NOW(3) WHERE user_id=#{userId} AND role IN ('admin','operator','assistant')")
  int updateCustomTag(@Param("userId") String userId,@Param("tag") String tag);

  @Select("SELECT role,joined_year AS joinedYear,custom_tag AS customTag,avatar,avatar_url AS avatarUrl FROM gcw_profiles WHERE user_id=#{userId} UNION ALL SELECT COALESCE(p.role,a.role) AS role,p.joined_year AS joinedYear,p.custom_tag AS customTag,p.avatar,p.avatar_url AS avatarUrl FROM sys_admin_users a LEFT JOIN gcw_profiles p ON p.user_id=a.linked_profile_user_id WHERE CONCAT('admin:',a.id)=#{userId} LIMIT 1")
  Map<String,Object> findAuthorIdentity(@Param("userId") String userId);
  @Select("SELECT user_id AS userId, member_no AS memberNo, display_name AS displayName, avatar, avatar_url AS avatarUrl, role, status, valid_from AS validFrom, valid_until AS validUntil, group_no AS groupNo, joined_year AS joinedYear, member_year AS memberYear, custom_tag AS customTag, rights, contact, membership_method AS membershipMethod, membership_application_id AS membershipApplicationId, archive, created_at AS createdAt, updated_at AS updatedAt FROM gcw_profiles WHERE user_id=#{userId}")
  Map<String,Object> findProfileByUserId(@Param("userId") String userId);

  @Select("SELECT user_id AS userId, member_no AS memberNo, display_name AS displayName, avatar, avatar_url AS avatarUrl, role, status, valid_from AS validFrom, valid_until AS validUntil, group_no AS groupNo, joined_year AS joinedYear, member_year AS memberYear, custom_tag AS customTag, rights, contact, membership_method AS membershipMethod, membership_application_id AS membershipApplicationId, archive, created_at AS createdAt, updated_at AS updatedAt FROM gcw_profiles WHERE contact=#{contact} LIMIT 1")
  Map<String,Object> findProfileByContact(@Param("contact") String contact);

  @Insert("INSERT INTO gcw_profiles(user_id,member_no,display_name,avatar_url,role,status,valid_from,valid_until,group_no,joined_year,member_year,rights,contact,archive) VALUES(#{userId},#{memberNo},#{displayName},#{avatarUrl},#{role},'active',#{validFrom},#{validUntil},#{groupNo},#{joinedYear},#{joinedYear},#{rights},#{contact},JSON_OBJECT())")
  int insertProfile(@Param("userId") String userId, @Param("memberNo") String memberNo, @Param("displayName") String displayName,
    @Param("avatarUrl") String avatarUrl, @Param("role") String role, @Param("validFrom") LocalDate validFrom,
    @Param("validUntil") LocalDate validUntil, @Param("groupNo") Integer groupNo, @Param("joinedYear") Integer joinedYear,
    @Param("rights") String rights, @Param("contact") String contact);

  @Update("UPDATE gcw_profiles SET display_name=#{displayName}, status=#{status}, valid_from=#{validFrom}, valid_until=#{validUntil}, group_no=#{groupNo}, rights=#{rights}, contact=#{contact}, updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateProfile(@Param("userId") String userId, @Param("displayName") String displayName, @Param("status") String status,
    @Param("validFrom") LocalDate validFrom, @Param("validUntil") LocalDate validUntil,
    @Param("groupNo") Integer groupNo, @Param("rights") String rights, @Param("contact") String contact);

  @Update("UPDATE gcw_profiles SET display_name=#{displayName}, updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateDisplayName(@Param("userId") String userId, @Param("displayName") String displayName);

  @Update("UPDATE gcw_profiles SET avatar=#{path}, avatar_url=NULL, updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateAvatar(@Param("userId") String userId, @Param("path") String path);

  @Update("UPDATE gcw_profiles SET contact=#{contact}, updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateContact(@Param("userId") String userId, @Param("contact") String contact);

  @Update("UPDATE gcw_profiles SET avatar_url=#{avatarUrl}, updated_at=NOW(3) WHERE user_id=#{userId} AND (avatar IS NULL OR TRIM(avatar)='') AND (avatar_url IS NULL OR TRIM(avatar_url)='')")
  int updateProfileAvatarIfEmpty(@Param("userId") String userId, @Param("avatarUrl") String avatarUrl);

  @Update("UPDATE gcw_profiles SET archive=JSON_MERGE_PATCH(COALESCE(archive,JSON_OBJECT()), JSON_OBJECT(#{kind}, JSON_EXTRACT(#{value}, '$'))), updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateArchive(@Param("userId") String userId, @Param("kind") String kind, @Param("value") String value);

  @Update("UPDATE gcw_profiles SET archive=JSON_MERGE_PATCH(COALESCE(archive,JSON_OBJECT()), JSON_OBJECT('letter', JSON_EXTRACT(#{value}, '$'))), updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateArchiveText(@Param("userId") String userId, @Param("value") String value);

  @Update("UPDATE gcw_profiles SET archive=JSON_MERGE_PATCH(COALESCE(archive,JSON_OBJECT()), JSON_OBJECT('vision', JSON_EXTRACT(#{value}, '$'))), updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateArchiveVision(@Param("userId") String userId, @Param("value") String value);

  @Update("UPDATE gcw_profiles SET archive=JSON_MERGE_PATCH(COALESCE(archive,JSON_OBJECT()), JSON_OBJECT('goals', JSON_EXTRACT(#{value}, '$'))), updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateArchiveGoals(@Param("userId") String userId, @Param("value") String value);

  @Select("SELECT openid, unionid, nickname, avatar_url AS avatarUrl, user_id AS userId FROM gcw_wechat_identities WHERE openid=#{openid}")
  Map<String,Object> findWechatIdentity(@Param("openid") String openid);

  @Select("SELECT COUNT(*) FROM gcw_verified_phone_identities WHERE openid=#{openid}")
  int countVerifiedPhone(@Param("openid") String openid);

  @Select("SELECT COUNT(*) FROM gcw_verified_phone_identities v JOIN gcw_wechat_identities w ON w.openid=v.openid JOIN gcw_profiles p ON p.user_id=w.user_id AND p.contact=v.phone WHERE w.user_id=#{userId}")
  int countVerifiedPhoneForUser(@Param("userId") String userId);

  @Select("SELECT openid,avatar_url AS avatarUrl,user_id AS userId FROM gcw_wechat_identities WHERE openid=#{openid} FOR UPDATE")
  @Options(flushCache=Options.FlushCachePolicy.TRUE,useCache=false)
  Map<String,Object> lockWechatIdentity(@Param("openid") String openid);

  @Insert("INSERT INTO gcw_wechat_identities(openid,unionid,nickname,avatar_url,user_id) VALUES(#{openid},#{unionid},#{nickname},#{avatarUrl},NULL) ON DUPLICATE KEY UPDATE unionid=COALESCE(VALUES(unionid),unionid), nickname=COALESCE(VALUES(nickname),nickname), avatar_url=COALESCE(VALUES(avatar_url),avatar_url)")
  int upsertWechatIdentity(@Param("openid") String openid, @Param("unionid") String unionid,
    @Param("nickname") String nickname, @Param("avatarUrl") String avatarUrl);

  @Update("UPDATE gcw_wechat_identities SET user_id=#{userId}, updated_at=NOW(3) WHERE openid=#{openid}")
  int bindWechatIdentity(@Param("openid") String openid, @Param("userId") String userId);

  @Select("SELECT id, code, member_no AS memberNo, display_name AS displayName, role, group_no AS groupNo, rights, valid_from AS validFrom, valid_until AS validUntil, contact, member_year AS memberYear, custom_tag AS customTag, status FROM gcw_member_invites WHERE status='pending' AND LOWER(TRIM(COALESCE(contact,''))) = LOWER(#{contact}) ORDER BY id LIMIT 1")
  Map<String,Object> findPendingInviteByContact(@Param("contact") String contact);

  @Select("SELECT id, code, member_no AS memberNo, display_name AS displayName, role, group_no AS groupNo, rights, valid_from AS validFrom, valid_until AS validUntil, contact, member_year AS memberYear, custom_tag AS customTag, status, bound_user_id AS boundUserId, bound_at AS boundAt, created_at AS createdAt FROM gcw_member_invites WHERE id=#{id}")
  Map<String,Object> findInviteById(@Param("id") long id);

  @Select("SELECT id,display_name AS displayName,contact,status,bound_user_id AS boundUserId,bound_at AS boundAt FROM gcw_member_invites WHERE id=#{id} FOR UPDATE")
  @Options(flushCache=Options.FlushCachePolicy.TRUE,useCache=false)
  Map<String,Object> lockInviteById(@Param("id") long id);

  @Update("UPDATE gcw_member_invites SET display_name=#{name},contact=#{contact} WHERE id=#{id} AND status='pending' AND bound_user_id IS NULL AND bound_at IS NULL")
  int updatePendingInvite(@Param("id") long id,@Param("name") String name,@Param("contact") String contact);

  @Update("UPDATE gcw_member_invites SET status='bound', bound_user_id=#{userId}, bound_at=NOW(3) WHERE id=#{id} AND status='pending'")
  int bindInvite(@Param("id") long id, @Param("userId") String userId);

  @Select("SELECT COUNT(*) FROM gcw_profiles WHERE user_id=#{userId}")
  int countProfile(@Param("userId") String userId);

  @Select("SELECT COUNT(*) FROM gcw_profiles WHERE status='active' AND user_id=#{userId}")
  int countActiveProfile(@Param("userId") String userId);

  @Select("SELECT group_no AS groupNo, name, assistant_user_id AS assistantUserId FROM gcw_member_groups ORDER BY group_no")
  List<Map<String,Object>> listGroups();

  @Select("SELECT user_id AS userId, member_no AS memberNo, display_name AS displayName, avatar, avatar_url AS avatarUrl, role, status, valid_from AS validFrom, valid_until AS validUntil, group_no AS groupNo, joined_year AS joinedYear, member_year AS memberYear, custom_tag AS customTag, rights, contact, membership_method AS membershipMethod, created_at AS createdAt FROM gcw_profiles ORDER BY member_no")
  List<Map<String,Object>> listProfiles();

  @Select("<script>SELECT id, code, member_no AS memberNo, display_name AS displayName, role, group_no AS groupNo, rights, valid_from AS validFrom, valid_until AS validUntil, contact, member_year AS memberYear, custom_tag AS customTag, status, bound_user_id AS boundUserId, bound_at AS boundAt, created_at AS createdAt FROM gcw_member_invites <where><if test=\"search != null and search != ''\">code LIKE CONCAT('%',#{search},'%') OR display_name LIKE CONCAT('%',#{search},'%') OR contact LIKE CONCAT('%',#{search},'%')</if></where> ORDER BY id DESC</script>")
  List<Map<String,Object>> listInvites(@Param("search") String search);

  @Insert("INSERT INTO gcw_member_invites(code,member_no,display_name,role,group_no,rights,valid_from,valid_until,contact,status,member_year,custom_tag) VALUES(#{code},#{memberNo},#{displayName},#{role},#{groupNo},#{rights},#{validFrom},#{validUntil},#{contact},'pending',#{memberYear},#{customTag})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertInvite(Map<String,Object> invite);

  @Update("UPDATE gcw_member_invites SET status='revoked' WHERE id=#{id}")
  int revokeInvite(@Param("id") long id);

  @Delete("DELETE FROM gcw_member_invites WHERE id=#{id}")
  int deleteInvite(@Param("id") long id);

  @Select("SELECT display_name FROM gcw_profiles WHERE user_id=#{userId}")
  String findDisplayName(@Param("userId") String userId);
}
