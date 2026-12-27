package com.growthclub.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import com.growthclub.security.*;
import com.growthclub.service.MemberService;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class QaMedia {

  private final JdbcTemplate db;
  private final MemberService member;
  private final MediaProperties props;
  private final StorageLocations locations;
  private final ObjectMapper json;
  private final MediaUploads uploads;

  public QaMedia(
    JdbcTemplate db,
    MemberService member,
    MediaProperties props,
    StorageLocations locations,
    ObjectMapper json,
    MediaUploads uploads
  ) {
    this.db = db;
    this.member = member;
    this.props = props;
    this.locations = locations;
    this.json = json;
    this.uploads = uploads;
  }

  public static String owner() {
    return CourseMedia.owner() + "|qa";
  }

  public List<Map<String, Object>> assets() {
    member.requirePermission("manage_questions");
    return db.queryForList(
      "SELECT a.id,a.original_name AS name,f.size_bytes AS size FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id WHERE a.owner_id=? AND a.status='READY' ORDER BY a.created_at DESC LIMIT 200",
      owner()
    );
  }

  private Map<String, Object> asset(String id) {
    var rows = db.queryForList(
      "SELECT a.*,b.storage_path AS object_key,b.storage_location_id FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE a.id=? AND a.status='READY'",
      id
    );
    if (rows.isEmpty()) throw ApiException.notFound(
      "media_not_ready",
      "视频不存在或尚未就绪。"
    );
    return rows.getFirst();
  }

  private boolean canPreview(String id, AuthPrincipal actor) {
    boolean permission =
      CurrentIdentityResolver.staff(actor.role()) &&
      ("admin".equals(actor.role()) ||
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_role_permissions WHERE role=? AND perm_key='manage_questions' AND enabled=1",
          Long.class,
          actor.role()
        ) > 0);
    return (
      permission &&
      (CourseMedia.owner(actor)
        .concat("|qa")
        .equals(asset(id).get("owner_id")) ||
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_qa_materials WHERE kind='replay' AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.mediaAssetId'))=?",
          Long.class,
          id
        ) > 0)
    );
  }

  public Map<String, Object> preview(String id) {
    member.requirePermission("manage_questions");
    if (!canPreview(id, SecurityUtils.current())) throw ApiException.forbidden(
      "forbidden",
      "无权预览此视频。"
    );
    return grant(id, null, null);
  }

  public Map<String, Object> playback(long rid) {
    member.requireActiveMember();
    var rows = db.queryForList(
      "SELECT m.* FROM gcw_qa_materials m JOIN gcw_qa_rounds r ON r.id=m.round_id WHERE r.id=? AND r.enabled=1 AND r.cancelled=0 AND m.kind='replay' AND m.state='published'",
      rid
    );
    if (rows.isEmpty()) throw ApiException.notFound(
      "replay_unpublished",
      "回放尚未发布。"
    );
    var m = rows.getFirst();
    try {
      var p = json.readTree(Maps.text(m.get("payload")));
      if ("EXTERNAL".equals(p.path("sourceType").asText())) return Maps.map(
        "url",
        p.path("url").asText(),
        "contentType",
        "video/mp4",
        "sourceType",
        "EXTERNAL"
      );
      return grant(
        p.path("mediaAssetId").asText(),
        rid,
        Maps.longValue(m.get("id"))
      );
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private Map<String, Object> grant(String id, Long rid, Long mid) {
    uploads.available();
    var a = asset(id);
    if (
      !locations
        .get(Maps.text(a.get("storage_location_id")))
        .readable(Maps.text(a.get("object_key")))
    ) throw ApiException.notFound("media_missing", "视频文件暂不可用。");
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String token = Base64.getUrlEncoder()
      .withoutPadding()
      .encodeToString(bytes);
    var actor = SecurityUtils.current();
    db.update(
      "INSERT INTO gcw_media_grants(token_hash,asset_id,actor_id,actor_type,purpose,expires_at,business_type,qa_round_id,qa_material_id) VALUES(?,?,?,?,'play',TIMESTAMPADD(SECOND,?,NOW(3)),'qa',?,?)",
      MediaDigests.text(token),
      id,
      actor.id(),
      actor.userType(),
      props.getGrantSeconds(),
      rid,
      mid
    );
    return Maps.map(
      "url",
      "/api/media/stream/" + token,
      "expiresAt",
      MediaUploads.grantExpiry(db, MediaDigests.text(token)),
      "contentType",
      "video/mp4",
      "sourceType",
      "UPLOAD"
    );
  }

  void validate(Map<String, Object> grant, AuthPrincipal actor) {
    String id = Maps.text(grant.get("asset_id"));
    boolean valid;
    if (grant.get("qa_round_id") == null) valid = canPreview(id, actor);
    else valid =
      actor.isMemberAccount() &&
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_materials m JOIN gcw_qa_rounds r ON r.id=m.round_id WHERE m.id=? AND r.id=? AND r.enabled=1 AND r.cancelled=0 AND m.state='published' AND m.kind='replay' AND JSON_UNQUOTE(JSON_EXTRACT(m.payload,'$.mediaAssetId'))=?",
        Long.class,
        grant.get("qa_material_id"),
        grant.get("qa_round_id"),
        id
      ) == 1;
    if (!valid) throw ApiException.forbidden(
      "media_access_revoked",
      "回放已撤下或无权访问。"
    );
  }
}
