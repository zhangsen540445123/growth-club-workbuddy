package com.growthclub.media;

import com.growthclub.common.*;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.*;
import com.growthclub.service.MemberService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.security.SecureRandom;
import java.util.*;

@Service
public class CourseMedia {
  private final JdbcTemplate jdbc;
  private final MemberService member;
  private final MemberMapper mapper;
  private final CurrentIdentityResolver identities;
  private final StorageLocations locations;
  private final MediaProperties props;
  private final MediaUploads uploads;
  private final List<CourseSourceResolver> sources;
  private final List<MediaDeliveryResolver> deliveries;
  private final SecureRandom random=new SecureRandom();
  @org.springframework.beans.factory.annotation.Autowired private QaMedia qaMedia;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.vod.VodService vod;
  public CourseMedia(JdbcTemplate jdbc,MemberService member,MemberMapper mapper,CurrentIdentityResolver identities,StorageLocations locations,MediaProperties props,MediaUploads uploads){
    this(jdbc,member,mapper,identities,locations,props,uploads,List.of(new ExternalCourseSource(),new UploadedCourseSource()),List.of(new InternalMediaDelivery()));
  }
  @org.springframework.beans.factory.annotation.Autowired
  public CourseMedia(JdbcTemplate jdbc,MemberService member,MemberMapper mapper,CurrentIdentityResolver identities,StorageLocations locations,MediaProperties props,MediaUploads uploads,List<CourseSourceResolver> sources,List<MediaDeliveryResolver> deliveries){
    this.jdbc=jdbc;this.member=member;this.mapper=mapper;this.identities=identities;this.locations=locations;this.props=props;this.uploads=uploads;
    this.sources=List.copyOf(sources);
    this.deliveries=List.copyOf(deliveries);
  }
  public static String owner(){return owner(SecurityUtils.current());}
  static String owner(AuthPrincipal actor){return actor.userType()+":"+actor.id();}
  public static String externalUrl(String raw){
    String url=raw==null?"":raw.trim();if(url.isEmpty())return url;
    try{
      URI uri=new URI(url);
      if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||url.length()>1024)throw new IllegalArgumentException();
    }catch(Exception e){throw ApiException.badRequest("invalid_media_source","请输入可直接播放的 HTTPS 视频地址。");}
    return url;
  }
  public void validate(String source,String url,String asset,boolean published){
    var resolved=resolve(source,url,asset,published);
    if(resolved.assetId()!=null){var row=asset(resolved.assetId());if(!canEdit(row,SecurityUtils.current()))throw ApiException.forbidden("forbidden","不能使用其他账号尚未关联课程的资源。");}
  }
  public void validate(String source,String url,String asset,String vodAsset,boolean published){
    if("NONE".equals(source)){
      if(!Maps.text(url).isBlank()||!Maps.text(asset).isBlank()||!Maps.text(vodAsset).isBlank())throw MediaUploads.invalid("暂不关联视频时不能同时指定视频资源。");
      return;
    }
    if("VOD".equals(source)){vod.validateCourse(vodAsset);return;}
    validate(source,url,asset,published);
  }
  public void lockChanges(){uploads.lockControl();}
  public static boolean hasVideo(Map<String,Object> course){
    return switch(Maps.text(course.get("sourceType"))){
      case "VOD"->!Maps.text(course.get("vodAssetId")).isBlank();
      case "UPLOAD"->!Maps.text(course.get("mediaAssetId")).isBlank();
      case "EXTERNAL"->!Maps.text(course.get("videoUrl")).isBlank()||!Maps.text(course.get("url")).isBlank();
      default->false;
    };
  }
  private CourseSourceResolver.Source resolve(String type,String url,String asset,boolean published){
    return sources.stream().filter(source->source.sourceType().equals(type)).findFirst().orElseThrow(()->MediaUploads.invalid("视频来源无效。")).resolve(url,asset,published);
  }
  public List<Map<String,Object>> listAssets(){
    member.requirePermission("manage_courses");
    return jdbc.queryForList("SELECT a.id,a.original_name AS name,a.duration_seconds AS duration,a.width,a.height,f.size_bytes AS size FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id WHERE a.owner_id=? AND a.status='READY' ORDER BY a.created_at DESC LIMIT 200",owner());
  }
  private Map<String,Object> asset(String id){
    var rows=jdbc.queryForList("SELECT a.*,f.content_type,f.size_bytes,b.storage_path AS object_key,b.storage_location_id FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE a.id=? AND a.status='READY'",MediaUploads.id(id));
    if(rows.isEmpty())throw ApiException.notFound("media_not_ready","视频不存在或尚未就绪。");return rows.getFirst();
  }
  private boolean manage(AuthPrincipal actor){return "admin".equals(actor.role())||(CurrentIdentityResolver.staff(actor.role())&&mapper.listEnabledPermissions(actor.role()).contains("manage_courses"));}
  private boolean canEdit(Map<String,Object> asset,AuthPrincipal actor){
    return manage(actor)&&(owner(actor).equals(asset.get("owner_id"))||jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE media_asset_id=? AND deleted_at IS NULL",Long.class,asset.get("id"))>0);
  }
  public Map<String,Object> preview(String assetId,boolean download){
    member.requirePermission("manage_courses");uploads.available();var row=asset(assetId);
    if(!canEdit(row,SecurityUtils.current()))throw ApiException.notFound("not_found","视频不存在。");
    return grant(row,null,download);
  }
  public Map<String,Object> playback(long courseId,boolean download){
    member.requireActiveMember();uploads.available();
    var courses=jdbc.queryForList("SELECT source_type,media_asset_id,video_url,vod_asset_id,vod_download_allowed FROM gcw_courses WHERE id=? AND published=1 AND deleted_at IS NULL",courseId);
    if(courses.isEmpty())throw ApiException.notFound("course_unpublished","课程尚未发布。");var course=courses.getFirst();
    if(!hasVideo(Maps.camelMap(course)))throw ApiException.notFound("course_video_not_configured","课程视频待补充。");
    if("VOD".equals(course.get("source_type")))return vod.playback(Maps.text(course.get("vod_asset_id")),false,Maps.flag(course.get("vod_download_allowed")),download);
    var resolved=resolve(Maps.text(course.get("source_type")),Maps.text(course.get("video_url")),Maps.text(course.get("media_asset_id")),true);
    if(resolved.externalUrl()!=null)return descriptor(resolved.externalUrl(),null,Maps.text(course.get("source_type")));
    return grant(asset(resolved.assetId()),courseId,download);
  }
  public Map<String,Object> publicPlayback(long courseId){
    uploads.available();
    var rows=jdbc.queryForList("SELECT source_type,video_url,media_asset_id,vod_asset_id FROM gcw_courses WHERE id=? AND published=1 AND public_access=1 AND deleted_at IS NULL",courseId);
    if(rows.isEmpty())throw ApiException.notFound("course_unpublished","课程未公开或已下架。");var c=rows.getFirst();
    if(!hasVideo(Maps.camelMap(c)))throw ApiException.notFound("course_video_not_configured","课程视频待补充。");
    if("VOD".equals(c.get("source_type")))return vod.publicCoursePlayback(courseId);
    var resolved=resolve(Maps.text(c.get("source_type")),Maps.text(c.get("video_url")),Maps.text(c.get("media_asset_id")),true);
    if(resolved.externalUrl()!=null)return descriptor(resolved.externalUrl(),null,"EXTERNAL");
    return grant(asset(resolved.assetId()),courseId,false,true);
  }
  private Map<String,Object> grant(Map<String,Object> asset,Long courseId,boolean download){
    return grant(asset,courseId,download,false);
  }
  private Map<String,Object> grant(Map<String,Object> asset,Long courseId,boolean download,boolean publicCourse){
    var provider=locations.get(Maps.text(asset.get("storage_location_id")));
    if(!provider.readable(Maps.text(asset.get("object_key"))))throw ApiException.notFound("media_missing","视频文件暂不可用，请联系管理员。");
    byte[] value=new byte[32];random.nextBytes(value);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(value);var actor=publicCourse?null:SecurityUtils.current();
    jdbc.update("INSERT INTO gcw_media_grants(token_hash,asset_id,course_id,actor_id,actor_type,purpose,expires_at) VALUES(?,?,?,?,?,?,TIMESTAMPADD(SECOND,?,NOW(3)))",MediaDigests.text(token),asset.get("id"),courseId,publicCourse?"public-course":actor.id(),publicCourse?"guest":actor.userType(),download?"download":"play",props.getGrantSeconds());
    String expiry=MediaUploads.grantExpiry(jdbc,MediaDigests.text(token));
    return descriptor("/api/media/stream/"+token,expiry,"UPLOAD");
  }
  private Map<String,Object> descriptor(String url,String expiry,String source){return Maps.map("url",url,"expiresAt",expiry,"contentType","video/mp4","sourceType",source,"variants",List.of(),"subtitles",List.of());}
  public Map<String,String> stream(String token){
    if(token==null||!token.matches("[A-Za-z0-9_-]{43}"))throw ApiException.unauthorized("media_grant_invalid","播放地址无效或已过期，请重新打开视频。");
    uploads.available();
    var grants=jdbc.queryForList("SELECT * FROM gcw_media_grants WHERE token_hash=? AND expires_at>NOW(3)",MediaDigests.text(token));
    if(grants.isEmpty())throw ApiException.unauthorized("media_grant_invalid","播放地址无效或已过期，请重新打开视频。");var grant=grants.getFirst();
    boolean publicCourse="guest".equals(grant.get("actor_type"))&&"public-course".equals(grant.get("actor_id"));
    AuthPrincipal actor=publicCourse?null:identities.resolve(new AuthPrincipal(Maps.text(grant.get("actor_id")),Maps.text(grant.get("actor_type")),"member",""));
    if(!publicCourse&&actor==null)throw ApiException.forbidden("media_access_revoked","账号已停用或无权访问视频。");
    var asset=asset(Maps.text(grant.get("asset_id")));
    if(publicCourse){
      if(grant.get("course_id")==null||jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE id=? AND published=1 AND public_access=1 AND deleted_at IS NULL AND source_type='UPLOAD' AND media_asset_id=?",Integer.class,grant.get("course_id"),asset.get("id"))!=1)throw ApiException.forbidden("media_access_revoked","课程已取消公开或视频已更换。");
    }else if("qa".equals(grant.get("business_type"))){qaMedia.validate(grant,actor);}
    else if(grant.get("course_id")!=null){
      if(!actor.isMemberAccount()||jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE id=? AND published=1 AND deleted_at IS NULL AND source_type='UPLOAD' AND media_asset_id=?",Integer.class,grant.get("course_id"),asset.get("id"))!=1)throw ApiException.forbidden("media_access_revoked","课程已下架、删除或视频已更换。");
    }else if(!canEdit(asset,actor))throw ApiException.forbidden("media_access_revoked","当前账号无权预览此视频。");
    var provider=locations.get(Maps.text(asset.get("storage_location_id")));String key=Maps.text(asset.get("object_key"));
    if(!provider.readable(key))throw ApiException.notFound("media_missing","视频文件暂不可用。");
    var headers=new LinkedHashMap<>(deliveries.stream().filter(delivery->delivery.supports(provider)).findFirst()
        .orElseThrow(()->new ApiException(503,"media_delivery_unavailable","视频交付方式尚未配置。")).resolve(provider,key));
    headers.put("Content-Disposition","download".equals(grant.get("purpose"))?"attachment; filename=course.mp4":"inline");
    return headers;
  }
}
