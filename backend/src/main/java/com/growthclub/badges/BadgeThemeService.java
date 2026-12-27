package com.growthclub.badges;

import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.*;
import com.growthclub.media.DatabaseMutex;
import com.growthclub.security.*;
import com.growthclub.service.AuditService;
import com.growthclub.storage.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

@Service
public class BadgeThemeService {
  public static final String CONFIG_KEY="_badgeTheme";
  private static final Set<String> BUILTIN_FILES=Set.of("clip","mail","grid","book","pen","spark","home-hidden","heart-hidden","spark-hidden");
  private final JdbcTemplate jdbc;
  private final MemberMapper members;
  private final FileMapper files;
  private final StorageService storage;
  private final AppProperties app;
  private final BadgeThemeProperties limits;
  private final JsonSupport json;
  private final AuditService audit;
  private final DatabaseMutex mutex;
  private final TransactionTemplate tx;

  public BadgeThemeService(JdbcTemplate jdbc,MemberMapper members,FileMapper files,StorageService storage,
      AppProperties app,BadgeThemeProperties limits,JsonSupport json,AuditService audit,DatabaseMutex mutex,PlatformTransactionManager manager) {
    this.jdbc=jdbc;this.members=members;this.files=files;this.storage=storage;this.app=app;this.limits=limits;
    this.json=json;this.audit=audit;this.mutex=mutex;this.tx=new TransactionTemplate(manager);
  }
  private void requirePermission() {
    var p=SecurityUtils.current();
    if(!"admin".equals(p.role())&&(!CurrentIdentityResolver.staff(p.role())||!members.listEnabledPermissions(p.role()).contains("manage_rules")))
      throw ApiException.forbidden("forbidden","当前身份没有管理成长徽章的权限。");
  }
  private static ApiException conflict(){return new ApiException(409,"badge_theme_conflict","主题已被更新，请保留当前调整并重新打开最新版本。");}
  private Map<String,Object> theme(String id,boolean lock) {
    var rows=jdbc.queryForList("SELECT * FROM gcw_badge_themes WHERE id=?"+(lock?" FOR UPDATE":""),id);
    if(rows.isEmpty())throw ApiException.notFound("not_found","徽章主题不存在。");
    return Maps.camelMap(rows.getFirst());
  }
  private void revision(Map<String,Object> theme,long revision,boolean draft) {
    if(Maps.longValue(theme.get("revision"))!=revision)throw conflict();
    if(draft&&!"draft".equals(theme.get("status")))throw ApiException.badRequest("theme_immutable","已发布主题不可修改，请复制为草稿。");
  }
  private void log(String action,String id,Object detail){var p=SecurityUtils.current();audit.log(p.id(),p.displayName(),action,"gcw_badge_themes",id,detail);}
  private List<Map<String,Object>> catalog(){return Maps.camelList(members.listAllBadges());}
  private Map<String,Object> config(boolean lock) {
    String value=jdbc.queryForObject("SELECT value FROM gcw_app_config WHERE `key`=?"+(lock?" FOR UPDATE":""),String.class,CONFIG_KEY);
    try{return json.mapper().readValue(value,new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});}
    catch(Exception e){throw new IllegalStateException("Invalid badge theme configuration",e);}
  }
  public void lockConfiguration(){config(true);}
  public void validateRestoredConfiguration(boolean hasThemes) {
    if(!hasThemes) {
      jdbc.update("INSERT INTO gcw_badge_themes(id,name,status,created_by) VALUES('builtin','原版徽章','published','system')");
      jdbc.update("INSERT INTO gcw_badge_theme_slots(theme_id,badge_key,builtin_path) SELECT 'builtin',`key`,CONCAT('/assets/ui/badge-',icon,IF(hidden=1,'-hidden',''),'.png') FROM gcw_badges WHERE `key` IN ('first','dream','direction','learn','review','good','restart','warm','surprise')");
      jdbc.update("INSERT INTO gcw_app_config(`key`,value,updated_by) VALUES(?,?,'system') ON DUPLICATE KEY UPDATE value=VALUES(value)",CONFIG_KEY,json.write(Maps.map("themeId","builtin","version",System.currentTimeMillis())));
    } else {
      var active=config(false);var restored=theme(Maps.text(active.get("themeId")),false);
      if(!"published".equals(restored.get("status")))throw ApiException.badRequest("invalid_input","备份的启用主题必须是已发布版本。");
      Integer dangling=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_badge_theme_slots s LEFT JOIN gcw_badges b ON b.`key`=s.badge_key LEFT JOIN gcw_badge_theme_images i ON i.id=s.image_id WHERE b.`key` IS NULL OR (s.image_id IS NOT NULL AND (i.id IS NULL OR i.theme_id<>s.theme_id))",Integer.class);
      if(dangling!=null&&dangling>0)throw ApiException.badRequest("invalid_input","备份包含无效的徽章槽位引用。");
      // Published references are retained even when bytes are restored separately; never silently replace artwork.
      jdbc.update("UPDATE gcw_badge_themes SET preview_revision=NULL,preview_catalog_hash=NULL");
    }
  }
  public void checkEnabledBadge(String key) {
    String active=Maps.text(config(false).get("themeId"));
    Map<String,Object> slot=slots(active).stream().filter(s->key.equals(s.get("key"))).findFirst().orElse(null);
    if(slot==null||!readable(slot))throw ApiException.badRequest("badge_artwork_missing","请先在当前主题补齐该徽章图片，再启用徽章。");
  }
  public Map<String,Object> list() {
    requirePermission();
    return Maps.map("themes",Maps.camelList(jdbc.queryForList("SELECT * FROM gcw_badge_themes ORDER BY created_at DESC,id")),"active",config(false),"catalog",catalog(),"limits",limits);
  }
  @Transactional public Map<String,Object> create(Map<String,Object> payload) {
    requirePermission();String name=Maps.text(payload.get("name")).trim();
    if(name.isBlank()||name.length()>120)throw ApiException.badRequest("invalid_input","请输入 1–120 字的主题名称。");
    String id=UUID.randomUUID().toString(),copy=Maps.text(payload.get("copyFrom"));
    jdbc.update("INSERT INTO gcw_badge_themes(id,name,created_by) VALUES(?,?,?)",id,name,SecurityUtils.current().id());
    if(!copy.isBlank()) {
      theme(copy,true);var imageIds=new HashMap<String,String>();
      for(var image:images(copy)) {
        String next=UUID.randomUUID().toString();imageIds.put(Maps.text(image.get("id")),next);
        jdbc.update("INSERT INTO gcw_badge_theme_images(id,theme_id,file_id,filename,width,height) VALUES(?,?,?,?,?,?)",next,id,image.get("fileId"),image.get("filename"),image.get("width"),image.get("height"));
      }
      for(var slot:slots(copy))jdbc.update("INSERT INTO gcw_badge_theme_slots(theme_id,badge_key,image_id,builtin_path) VALUES(?,?,?,?)",id,slot.get("key"),imageIds.get(Maps.text(slot.get("imageId"))),slot.get("builtinPath"));
    }
    log("create_badge_theme",id,Maps.map("copyFrom",copy));return detail(id);
  }
  public Map<String,Object> detail(String id) {
    requirePermission();return Maps.map("theme",theme(id,false),"catalog",catalog(),"slots",slots(id),"images",images(id),"active",config(false));
  }
  @Transactional public Map<String,Object> delete(String id,long expectedRevision) {
    requirePermission();var active=config(true);var current=theme(id,true);revision(current,expectedRevision,false);
    if(id.equals(active.get("themeId")))throw new ApiException(409,"badge_theme_active","当前启用的徽章主题不能删除，请先启用其他主题。");
    if("builtin".equals(id))throw new ApiException(409,"badge_theme_builtin","内置徽章主题是默认模板，不能删除。");
    // Delete only theme-owned relationships; shared file records and blobs stay intact.
    jdbc.update("DELETE FROM gcw_badge_theme_imports WHERE theme_id=?",id);
    jdbc.update("DELETE FROM gcw_badge_theme_slots WHERE theme_id=?",id);
    jdbc.update("DELETE FROM gcw_badge_theme_images WHERE theme_id=?",id);
    jdbc.update("DELETE FROM gcw_badge_themes WHERE id=?",id);
    log("delete_badge_theme",id,Maps.map("name",current.get("name"),"revision",expectedRevision,"status",current.get("status")));
    return Maps.map("deletedId",id);
  }
  private List<Map<String,Object>> images(String id) {
    var rows=Maps.camelList(jdbc.queryForList("SELECT i.*,f.access_key FROM gcw_badge_theme_images i JOIN gcw_files f ON f.id=i.file_id WHERE i.theme_id=? ORDER BY i.created_at,i.id",id));
    for(var row:rows)row.put("url",FileUrls.publicUrl(app.storage().publicBaseUrl(),Maps.text(row.remove("accessKey"))));
    return rows;
  }
  private List<Map<String,Object>> slots(String id) {
    var rows=Maps.camelList(jdbc.queryForList("SELECT s.badge_key AS `key`,s.image_id,s.builtin_path,f.access_key FROM gcw_badge_theme_slots s LEFT JOIN gcw_badge_theme_images i ON i.id=s.image_id LEFT JOIN gcw_files f ON f.id=i.file_id WHERE s.theme_id=?",id));
    for(var row:rows){String key=Maps.text(row.remove("accessKey"));row.put("artworkUrl",key.isBlank()?row.get("builtinPath"):FileUrls.publicUrl(app.storage().publicBaseUrl(),key));}
    return rows;
  }
  @Transactional public Map<String,Object> save(String id,Map<String,Object> payload) {
    requirePermission();var current=theme(id,true);revision(current,number(payload.get("revision")),true);
    String name=Maps.text(payload.get("name")).trim();if(name.isBlank()||name.length()>120)throw ApiException.badRequest("invalid_input","请输入有效的主题名称。");
    if(!(payload.get("slots") instanceof List<?> incoming))throw ApiException.badRequest("invalid_input","请提交完整槽位映射。");
    var keys=new HashSet<String>();for(var badge:catalog())keys.add(Maps.text(badge.get("key")));
    var ids=new HashSet<String>();for(var image:images(id))ids.add(Maps.text(image.get("id")));
    var allowedBuiltins=new HashSet<String>();
    // Built-in references may only be retained from an existing slot, never invented by clients.
    for(var slot:slots(id))if(slot.get("builtinPath")!=null)allowedBuiltins.add(Maps.text(slot.get("builtinPath")));
    var seenKeys=new HashSet<String>();var seenImages=new HashSet<String>();
    for(Object item:incoming) {
      if(!(item instanceof Map<?,?> s))throw ApiException.badRequest("invalid_input","槽位格式无效。");
      String key=Maps.text(s.get("key")),image=Maps.text(s.get("imageId")),builtin=Maps.text(s.get("builtinPath"));
      if(!keys.contains(key)||!seenKeys.add(key)||(!image.isBlank()&&(!ids.contains(image)||!seenImages.add(image)))||(!builtin.isBlank()&&(!allowedBuiltins.contains(builtin)||!image.isBlank())))
        throw ApiException.badRequest("invalid_input","槽位重复、图片不属于此主题或原版图片引用无效。");
    }
    if(!seenKeys.equals(keys))throw conflict();
    jdbc.update("DELETE FROM gcw_badge_theme_slots WHERE theme_id=?",id);
    for(Object item:incoming){var s=(Map<?,?>)item;jdbc.update("INSERT INTO gcw_badge_theme_slots(theme_id,badge_key,image_id,builtin_path) VALUES(?,?,?,?)",id,s.get("key"),empty(s.get("imageId")),empty(s.get("builtinPath")));}
    jdbc.update("UPDATE gcw_badge_themes SET name=?,revision=revision+1,preview_revision=NULL,preview_catalog_hash=NULL,updated_at=NOW(3) WHERE id=?",name,id);
    log("save_badge_theme",id,Maps.map("revision",payload.get("revision")));return detail(id);
  }
  private static Object empty(Object value){return Maps.text(value).isBlank()?null:value;}
  private static long number(Object value){Long n=Maps.longValue(value);if(n==null)throw ApiException.badRequest("invalid_input","缺少版本号。");return n;}
  private String catalogHash(){return digest(json.write(catalog()).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
  private boolean readable(Map<String,Object> slot) {
    if(slot.get("builtinPath")!=null)return BUILTIN_FILES.stream().anyMatch(icon->("/assets/ui/badge-"+icon+".png").equals(slot.get("builtinPath")));
    String id=Maps.text(slot.get("imageId"));if(id.isBlank())return false;
    try {
      String key=jdbc.queryForObject("SELECT f.access_key FROM gcw_badge_theme_images i JOIN gcw_files f ON f.id=i.file_id WHERE i.id=?",String.class,id);
      try(var in=storage.load(files.findByAccessKey(key)).getInputStream()) {
        BadgeArtwork.validate(in.readNBytes(BadgeArtwork.MAX_BYTES+1));return true;
      }
    }catch(Exception e){return false;}
  }
  private List<String> missing(String id) {
    var byKey=new HashMap<String,Map<String,Object>>();for(var slot:slots(id))byKey.put(Maps.text(slot.get("key")),slot);
    var missing=new ArrayList<String>();for(var badge:catalog())if(Maps.flag(badge.get("enabled"))) {
      var slot=byKey.get(Maps.text(badge.get("key")));if(slot==null||!readable(slot))missing.add(Maps.text(badge.get("name")));
    }
    return missing;
  }
  @Transactional public Map<String,Object> preview(String id,long revision) {
    requirePermission();lockConfiguration();var t=theme(id,true);revision(t,revision,false);
    String hash=catalogHash();jdbc.update("UPDATE gcw_badge_themes SET preview_revision=revision,preview_catalog_hash=? WHERE id=?",hash,id);
    var out=detail(id);out.put("missing",missing(id));out.put("previewRevision",revision);out.put("previewCatalogHash",hash);out.put("currentSlots",slots(Maps.text(config(false).get("themeId"))));return out;
  }
  @Transactional public Map<String,Object> publish(String id,Map<String,Object> payload) {
    requirePermission();lockConfiguration();var t=theme(id,true);revision(t,number(payload.get("revision")),false);
    var missing=missing(id);if(!missing.isEmpty())throw ApiException.badRequest("badge_artwork_missing","以下启用中的徽章缺少有效图片："+String.join("、",missing));
    if(!"published".equals(t.get("status"))){
      jdbc.update("UPDATE gcw_badge_themes SET status='published',updated_at=NOW(3) WHERE id=?",id);
      log("publish_badge_theme",id,Maps.map("revision",t.get("revision")));
    }
    return detail(id);
  }
  @Transactional public Map<String,Object> activate(String id,Map<String,Object> payload) {
    requirePermission();var active=config(true);var t=theme(id,true);long revision=number(payload.get("revision"));revision(t,revision,false);
    if(!"published".equals(t.get("status")))throw new ApiException(409,"badge_publish_required","请先发布此徽章主题，再单独启用。");
    if(!Objects.equals(Maps.longValue(t.get("previewRevision")),revision)||!catalogHash().equals(t.get("previewCatalogHash"))||!catalogHash().equals(payload.get("previewCatalogHash")))
      throw new ApiException(409,"badge_preview_required","主题或徽章规则已变化，请重新预览已保存版本。");
    var missing=missing(id);if(!missing.isEmpty())throw ApiException.badRequest("badge_artwork_missing","以下启用中的徽章缺少有效图片："+String.join("、",missing));
    long version=number(active.get("version"))+1;
    jdbc.update("UPDATE gcw_app_config SET value=?,updated_by=?,updated_at=NOW(3) WHERE `key`=?",json.write(Maps.map("themeId",id,"version",version)),SecurityUtils.current().id(),CONFIG_KEY);
    log("activate_badge_theme",id,Maps.map("version",version));return Maps.map("ok",true,"themeId",id,"version",version);
  }
  @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ) public Map<String,Object> memberProjection() {
    var active=config(false);String id=Maps.text(active.get("themeId"));var mapping=new HashMap<String,Object>();
    for(var slot:slots(id))mapping.put(Maps.text(slot.get("key")),slot.get("artworkUrl"));
    var catalog=Maps.camelList(members.listEnabledBadges());for(var badge:catalog)badge.put("artworkUrl",mapping.get(Maps.text(badge.get("key"))));
    return Maps.map("badgeCatalog",catalog,"badgeTheme",Maps.map("id",id,"version",active.get("version"),"name",theme(id,false).get("name")));
  }
  public Map<String,Object> upload(String id,MultipartFile file,String requestId,long revision,boolean zip) {
    requirePermission();if(requestId==null||!requestId.matches("[A-Za-z0-9_-]{8,64}"))throw ApiException.badRequest("invalid_input","缺少有效的上传请求编号。");
    long max=zip?limits.maxZipBytes():BadgeArtwork.MAX_BYTES;
    if(file==null||file.isEmpty()||file.getSize()>max)throw BadgeArtwork.invalid(zip?"ZIP 为空或超过压缩包大小限制。":"图片为空或超过 2MiB。");
    Path staged=null;
    try {
      Path root=Path.of(app.storage().uploadPath()).resolve(".staging");Files.createDirectories(root);
      staged=Files.createTempFile(root,"badge-",zip?".zip":".png");
      try(var in=file.getInputStream();var out=Files.newOutputStream(staged)) {
        long size=0;byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1){size+=n;if(size>max)throw BadgeArtwork.invalid("上传文件超过限制。");out.write(buffer,0,n);}
      }
      String hash;try(var in=Files.newInputStream(staged)){var d=sha256();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)d.update(b,0,n);d.update((zip?"zip:":"png:").getBytes());d.update(Maps.text(file.getOriginalFilename()).getBytes(java.nio.charset.StandardCharsets.UTF_8));hash=HexFormat.of().formatHex(d.digest());}
      try(var ignored=mutex.acquire("badge-import:"+id+":"+requestId,30)) {
        var previous=jdbc.queryForList("SELECT payload_hash,result_json FROM gcw_badge_theme_imports WHERE theme_id=? AND request_id=?",id,requestId);
        if(!previous.isEmpty()) {
          if(!hash.equals(previous.getFirst().get("payload_hash")))throw conflict();
          return json.mapper().readValue(Maps.text(previous.getFirst().get("result_json")),new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});
        }
        revision(theme(id,false),revision,true);
        List<BadgeArchive.Entry> entries;
        if(zip)entries=BadgeArchive.read(staged,limits);
        else {byte[] content=Files.readAllBytes(staged);entries=List.of(new BadgeArchive.Entry(Maps.text(file.getOriginalFilename()),content,BadgeArtwork.validate(content),"valid",""));}
        var names=new HashMap<String,List<String>>();for(var badge:catalog())names.computeIfAbsent(BadgeArtwork.matchName(Maps.text(badge.get("name"))+".png"),k->new ArrayList<>()).add(Maps.text(badge.get("key")));
        var matches=new HashMap<String,Integer>();for(var entry:entries)if(entry.bytes()!=null)matches.merge(BadgeArtwork.matchName(entry.name()),1,Integer::sum);
        var result=new ArrayList<Map<String,Object>>();var candidates=new ArrayList<Map<String,Object>>();
        // Store only validated bytes. The shared store owns its transaction and never deletes shared blobs on failure.
        for(var entry:entries) {
          var row=Maps.map("filename",entry.name(),"status",entry.status(),"reason",entry.reason());result.add(row);
          if(entry.bytes()==null)continue;
          var stored=storage.store(SecurityUtils.current().id(),new ArtworkFile(entry.name(),entry.bytes()),"public");String imageId=UUID.randomUUID().toString();
          var keys=names.getOrDefault(BadgeArtwork.matchName(entry.name()),List.of());
          String status=keys.size()>1||(!keys.isEmpty()&&matches.get(BadgeArtwork.matchName(entry.name()))>1)?"conflict":keys.size()==1?"matched":"unassigned";
          row.putAll(Maps.map("status",status,"imageId",imageId,"url",stored.get("url"),"matches",keys,"reason",status.equals("conflict")?"名称或候选图片重复，请手动分配":status.equals("unassigned")?"文件名未匹配当前徽章名称":""));
          candidates.add(Maps.map("id",imageId,"fileId",stored.get("id"),"filename",entry.name(),"width",entry.dimensions().width(),"height",entry.dimensions().height()));
        }
        String payloadHash=hash;
        return tx.execute(s->{var t=theme(id,true);revision(t,revision,true);
          for(var image:candidates)jdbc.update("INSERT INTO gcw_badge_theme_images(id,theme_id,file_id,filename,width,height) VALUES(?,?,?,?,?,?)",image.get("id"),id,image.get("fileId"),image.get("filename"),image.get("width"),image.get("height"));
          if(!candidates.isEmpty())jdbc.update("UPDATE gcw_badge_themes SET revision=revision+1,preview_revision=NULL,preview_catalog_hash=NULL,updated_at=NOW(3) WHERE id=?",id);
          var response=Maps.map("ok",true,"entries",result,"revision",revision+(candidates.isEmpty()?0:1));
          jdbc.update("INSERT INTO gcw_badge_theme_imports(theme_id,request_id,payload_hash,result_json) VALUES(?,?,?,?)",id,requestId,payloadHash,json.write(response));
          log("import_badge_theme",id,Maps.map("images",candidates.size(),"entries",entries.size()));return response;});
      }
    }catch(ApiException e){throw e;}
    catch(IOException|IllegalArgumentException e){throw BadgeArtwork.invalid("文件读取或 ZIP 检查失败，请确认文件完整后重试。");}
    finally{if(staged!=null)try{Files.deleteIfExists(staged);}catch(IOException ignored){}}
  }
  static String digest(byte[] bytes){return HexFormat.of().formatHex(sha256().digest(bytes));}
  private static MessageDigest sha256(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
  private record ArtworkFile(String filename,byte[] content) implements MultipartFile {
    public String getName(){return "file";}public String getOriginalFilename(){return filename;}public String getContentType(){return "image/png";}
    public boolean isEmpty(){return content.length==0;}public long getSize(){return content.length;}public byte[] getBytes(){return content.clone();}
    public InputStream getInputStream(){return new ByteArrayInputStream(content);}public void transferTo(File dest)throws IOException{Files.write(dest.toPath(),content);}
  }
}
