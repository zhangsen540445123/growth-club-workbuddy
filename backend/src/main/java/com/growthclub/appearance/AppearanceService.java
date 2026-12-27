package com.growthclub.appearance;

import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.*;
import com.growthclub.security.*;
import com.growthclub.service.AuditService;
import com.growthclub.storage.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static com.growthclub.appearance.AppearanceContract.*;

@Service
public class AppearanceService {
  public static final String CONFIG_KEY="_appearance";
  private final JdbcTemplate jdbc;
  private final MemberMapper members;
  private final FileMapper files;
  private final StorageService storage;
  private final AppProperties app;
  private final JsonSupport json;
  private final AuditService audit;
  private final AppearanceContract contract;
  private final ThemeResources resources;
  private final com.growthclub.badges.BadgeThemeService badgeThemes;
  public AppearanceService(JdbcTemplate jdbc,MemberMapper members,FileMapper files,StorageService storage,AppProperties app,JsonSupport json,AuditService audit,AppearanceContract contract,ThemeResources resources,com.growthclub.badges.BadgeThemeService badgeThemes) {
    this.jdbc=jdbc;this.members=members;this.files=files;this.storage=storage;this.app=app;this.json=json;this.audit=audit;this.contract=contract;this.resources=resources;this.badgeThemes=badgeThemes;
  }
  private void requirePermission(){var p=SecurityUtils.current();if(!"admin".equals(p.role())&&(!CurrentIdentityResolver.staff(p.role())||!members.listEnabledPermissions(p.role()).contains("manage_appearance")))throw ApiException.forbidden("forbidden","当前身份没有管理外观与皮肤的权限。");}
  private void log(String action,String id,Object details){var p=SecurityUtils.current();audit.log(p.id(),p.displayName(),action,"gcw_appearance_themes",id,details);}
  private Map<String,Object> parse(Object value){try{var result=json.mapper().readValue(Maps.text(value),new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});if(result==null)throw invalid("theme.json","必须为 JSON 对象。");return result;}catch(IOException e){throw invalid("theme.json","JSON 格式无效。");}}
  private Map<String,Object> row(String id,boolean lock){var rows=jdbc.queryForList("SELECT * FROM gcw_appearance_themes WHERE id=?"+(lock?" FOR UPDATE":""),id);if(rows.isEmpty())throw ApiException.notFound("not_found","皮肤不存在。");return Maps.camelMap(rows.getFirst());}
  private Map<String,Object> config(boolean lock){return parse(jdbc.queryForObject("SELECT value FROM gcw_app_config WHERE `key`=?"+(lock?" FOR UPDATE":""),String.class,CONFIG_KEY));}
  public void lockConfiguration(){config(true);}
  private void revision(Map<String,Object> row,Object revision,boolean draft){if(!(revision instanceof Number n)||n.longValue()!=Maps.longValue(row.get("revision")))throw new ApiException(409,"appearance_conflict","皮肤已被更新，请保留调整并重新读取最新版本。");if(draft&&!"draft".equals(row.get("status")))throw invalid("theme","已发布版本不可修改，请复制为草稿。");}
  private Map<String,Object> definition(Map<String,Object> row){return contract.normalize(parse(row.get("definition")));}
  private List<Map<String,Object>> images(String id){var rows=Maps.camelList(jdbc.queryForList("SELECT i.*,f.access_key FROM gcw_appearance_images i JOIN gcw_files f ON f.id=i.file_id WHERE i.theme_id=? ORDER BY i.created_at,i.id",id));for(var r:rows)r.put("url",FileUrls.publicUrl(app.storage().publicBaseUrl(),Maps.text(r.remove("accessKey"))));return rows;}
  private void checkReferences(String id,Map<String,Object> def,boolean read){var byId=new HashMap<String,Map<String,Object>>();for(var image:images(id))byId.put(Maps.text(image.get("id")),image);
    for(String group:List.of("assets","previews"))for(var e:map(def.get(group)).entrySet()) {
      var image=byId.get(Maps.text(e.getValue()));if(image==null)throw invalid(group+"."+e.getKey(),"图片不属于此皮肤。");
      if(read){byte[] bytes=readImage(image);ThemeImages.validate(bytes,Maps.text(image.get("filename")),group.equals("assets")?map(contract.slots().get(e.getKey())):Map.of());}
    }
  }
  private byte[] readImage(Map<String,Object> image){try(var in=storage.load(files.findById(Maps.longValue(image.get("fileId")))).getInputStream()){byte[] bytes=in.readNBytes(ThemeImages.MAX_IMAGE+1);if(bytes.length>ThemeImages.MAX_IMAGE)throw invalid("image","图片超过限制。");return bytes;}catch(IOException e){throw invalid("image","图片文件不可读取，请重新上传。");}}
  public Map<String,Object> list(){requirePermission();return Maps.map("themes",Maps.camelList(jdbc.queryForList("SELECT id,name,status,revision,created_at,updated_at FROM gcw_appearance_themes ORDER BY created_at DESC,id")),"active",config(false),"contract",contract.schema(),"badgePreview",badgeThemes.memberProjection());}
  public Map<String,Object> detail(String id){requirePermission();var theme=row(id,false);var def=definition(theme);theme.remove("definition");return Maps.map("theme",theme,"definition",def,"images",images(id),"active",config(false));}
  @Transactional public Map<String,Object> create(Map<String,Object> input){requirePermission();String source=Maps.text(input.getOrDefault("copyFrom","forest-original-v1"));var original=row(source,true);var def=definition(original);def.put("name",text(input.get("name"),"name",1,120));String id=UUID.randomUUID().toString();jdbc.update("INSERT INTO gcw_appearance_themes(id,name,definition,created_by) VALUES(?,?,?,?)",id,def.get("name"),json.write(def),SecurityUtils.current().id());
    var ids=new HashMap<String,String>();for(var image:images(source)){String next=UUID.randomUUID().toString();ids.put(Maps.text(image.get("id")),next);jdbc.update("INSERT INTO gcw_appearance_images(id,theme_id,file_id,filename,content_type,width,height) VALUES(?,?,?,?,?,?,?)",next,id,image.get("fileId"),image.get("filename"),image.get("contentType"),image.get("width"),image.get("height"));}
    for(String group:List.of("assets","previews"))map(def.get(group)).replaceAll((key,value)->ids.get(Maps.text(value)));jdbc.update("UPDATE gcw_appearance_themes SET definition=? WHERE id=?",json.write(def),id);log("create_appearance",id,Map.of("copyFrom",source));return detail(id);
  }
  @Transactional public Map<String,Object> save(String id,Map<String,Object> input){requirePermission();var current=row(id,true);revision(current,input.get("revision"),true);var def=contract.normalize(object(input,"definition"));checkReferences(id,def,true);jdbc.update("UPDATE gcw_appearance_themes SET name=?,definition=?,revision=revision+1,preview_revision=NULL,preview_hash=NULL,updated_at=NOW(3) WHERE id=?",def.get("name"),json.write(def),id);log("save_appearance",id,Map.of("revision",input.get("revision")));return detail(id);}
  @Transactional public Map<String,Object> delete(String id,long expectedRevision){
    requirePermission();var active=config(true);var current=row(id,true);revision(current,expectedRevision,false);
    if(id.equals(active.get("themeId")))throw new ApiException(409,"appearance_active","当前启用的皮肤不能删除，请先启用其他皮肤。");
    if(Set.of("forest-original-v1","orange-light-v1.3").contains(id))throw new ApiException(409,"appearance_builtin","内置皮肤是默认模板，不能删除。");
    if(id.equals(active.get("previousThemeId"))){active.put("previousThemeId",null);jdbc.update("UPDATE gcw_app_config SET value=?,updated_by=?,updated_at=NOW(3) WHERE `key`=?",json.write(active),SecurityUtils.current().id(),CONFIG_KEY);}
    // File records and shared blobs may also be used by copied themes.
    jdbc.update("DELETE FROM gcw_appearance_images WHERE theme_id=?",id);
    jdbc.update("DELETE FROM gcw_appearance_themes WHERE id=?",id);
    log("delete_appearance",id,Maps.map("name",current.get("name"),"revision",expectedRevision,"status",current.get("status")));
    return Maps.map("deletedId",id);
  }
  private String hash(Map<String,Object> def){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(json.write(def).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
  @Transactional public Map<String,Object> preview(String id,long revision){requirePermission();var current=row(id,true);revision(current,revision,false);var def=definition(current);checkReferences(id,def,true);String hash=hash(def);jdbc.update("UPDATE gcw_appearance_themes SET preview_revision=revision,preview_hash=? WHERE id=?",hash,id);return Maps.map("theme",detail(id).get("theme"),"appearance",projection(current,def),"previewHash",hash,"previewRevision",revision);}
  @Transactional public Map<String,Object> publish(String id,Map<String,Object> input){
    requirePermission();var current=row(id,true);revision(current,input.get("revision"),false);
    checkReferences(id,definition(current),true);
    if(!"published".equals(current.get("status"))){
      jdbc.update("UPDATE gcw_appearance_themes SET status='published',updated_at=NOW(3) WHERE id=?",id);
      log("publish_appearance",id,Map.of("revision",current.get("revision")));
    }
    return detail(id);
  }
  @Transactional public Map<String,Object> activate(String id,Map<String,Object> input){requirePermission();var active=config(true);var current=row(id,true);revision(current,input.get("revision"),false);var def=definition(current);String hash=hash(def);
    if(!"published".equals(current.get("status")))throw new ApiException(409,"appearance_publish_required","请先发布此皮肤，再单独启用。");
    if(!Objects.equals(Maps.longValue(current.get("previewRevision")),Maps.longValue(current.get("revision")))||!hash.equals(current.get("previewHash"))||!hash.equals(input.get("previewHash")))throw new ApiException(409,"appearance_preview_required","请先预览此皮肤已保存的最新版本。");
    if(!(input.get("activeVersion") instanceof Number n)||n.longValue()!=Maps.longValue(active.get("version")))throw new ApiException(409,"appearance_conflict","当前启用皮肤已变化，请刷新后重新预览。");
    checkReferences(id,def,true);long version=Maps.longValue(active.get("version"))+1;String previous=Maps.text(active.get("themeId"));jdbc.update("UPDATE gcw_app_config SET value=?,updated_by=?,updated_at=NOW(3) WHERE `key`=?",json.write(Maps.map("themeId",id,"version",version,"previousThemeId",previous.equals(id)?active.get("previousThemeId"):previous)),SecurityUtils.current().id(),CONFIG_KEY);log("activate_appearance",id,Map.of("version",version,"previousThemeId",previous));return active();
  }
  @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ) public Map<String,Object> active(){var active=config(false);var current=row(Maps.text(active.get("themeId")),false);var out=projection(current,definition(current));out.put("version",active.get("version"));return out;}
  private Map<String,Object> projection(Map<String,Object> current,Map<String,Object> def){var out=contract.copy(def);out.remove("previews");out.put("id",current.get("id"));out.put("revision",current.get("revision"));out.put("engineVersion",1);var urls=new LinkedHashMap<String,Object>();var images=new HashMap<String,Map<String,Object>>();for(var image:images(Maps.text(current.get("id"))))images.put(Maps.text(image.get("id")),image);
    for(String slot:contract.slots().keySet()){var image=images.get(Maps.text(map(def.get("assets")).get(slot)));urls.put(slot,image==null?"/api/appearance/builtin/"+def.get("basePreset")+"/"+slot+".png":image.get("url"));}
    out.put("assets",urls);var colors=new ArrayList<String>();for(Object role:map(contract.schema().get("iconRoles")).values())colors.add(Maps.text(map(def.get("tokens")).get(role)).substring(1));out.put("iconAtlas","/api/appearance/icons/"+String.join("-",colors)+".png");return out;
  }
  public Map<String,Object> inspect(MultipartFile file){requirePermission();var packet=packet(file);var result=new LinkedHashMap<String,Object>();var def=packet.definition;result.put("definition",def);result.put("entries",packet.entries.entrySet().stream().filter(e->!e.getKey().equals("theme.json")).map(e->Maps.map("path",e.getKey(),"bytes",e.getValue().length)).toList());return result;}
  private record Packet(Map<String,Object> definition,Map<String,byte[]> entries) {}
  private Packet packet(MultipartFile file){if(file==null||file.isEmpty()||file.getSize()>ThemeImages.MAX_ZIP)throw invalid("ZIP","压缩包为空或超过 50MiB。");try {var entries=ThemeImages.readZip(file.getInputStream());var def=contract.normalize(parse(new String(entries.get("theme.json"),StandardCharsets.UTF_8)));var used=new HashSet<String>();used.add("theme.json");for(String group:List.of("assets","previews"))for(var e:map(def.get(group)).entrySet()){String path=Maps.text(e.getValue());if(!path.startsWith(group+"/")||!entries.containsKey(path))throw invalid(group+"."+e.getKey(),"包内缺少图片："+path);ThemeImages.validate(entries.get(path),path,group.equals("assets")?map(contract.slots().get(e.getKey())):Map.of());used.add(path);}if(!used.equals(entries.keySet()))throw invalid("ZIP","存在未声明文件，请在 theme.json 中登记或移除。");return new Packet(def,entries);}catch(IOException e){throw invalid("ZIP","无法读取压缩包。");}}
  // SharedBlobStore commits file records separately; the response must see those committed rows.
  @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  public Map<String,Object> importZip(MultipartFile file){requirePermission();var packet=packet(file);var def=packet.definition;String id=UUID.randomUUID().toString();jdbc.update("INSERT INTO gcw_appearance_themes(id,name,definition,created_by) VALUES(?,?,?,?)",id,def.get("name"),json.write(def),SecurityUtils.current().id());var imported=new HashMap<String,String>();for(String group:List.of("assets","previews"))for(var e:map(def.get(group)).entrySet()){String path=Maps.text(e.getValue());String image=imported.computeIfAbsent(path,p->storeImage(id,p,ThemeImages.validate(packet.entries.get(p),p,Map.of())));e.setValue(image);}jdbc.update("UPDATE gcw_appearance_themes SET definition=? WHERE id=?",json.write(def),id);log("import_appearance",id,Map.of("images",imported.size()));return detail(id);}
  @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  public Map<String,Object> upload(String id,long revision,String slot,MultipartFile file){requirePermission();var current=row(id,true);revision(current,revision,true);if(!contract.slots().containsKey(slot))throw invalid("slot","图片槽位不存在。");if(file==null||file.isEmpty()||file.getSize()>ThemeImages.MAX_IMAGE)throw invalid("image","图片为空或超过 10MiB。");try {String name=Maps.text(file.getOriginalFilename());var image=ThemeImages.validate(file.getBytes(),name,map(contract.slots().get(slot)));String imageId=storeImage(id,name,image);var def=definition(current);map(def.get("assets")).put(slot,imageId);jdbc.update("UPDATE gcw_appearance_themes SET definition=?,revision=revision+1,preview_revision=NULL,preview_hash=NULL,updated_at=NOW(3) WHERE id=?",json.write(def),id);log("upload_appearance_image",id,Map.of("slot",slot));return detail(id);}catch(IOException e){throw invalid("image","图片读取失败。");}}
  private String storeImage(String id,String name,ThemeImages.Image image){var stored=storage.store(SecurityUtils.current().id(),new AppearanceImageFile(name,image.bytes(),image.contentType()),"public");String key=UUID.randomUUID().toString();String filename=name.substring(name.lastIndexOf('/')+1);jdbc.update("INSERT INTO gcw_appearance_images(id,theme_id,file_id,filename,content_type,width,height) VALUES(?,?,?,?,?,?,?)",key,id,stored.get("id"),filename,image.contentType(),image.width(),image.height());return key;}
  public byte[] exportZip(String id){requirePermission();var current=row(id,false);var def=definition(current);checkReferences(id,def,true);var entries=new LinkedHashMap<String,byte[]>();var byId=new HashMap<String,Map<String,Object>>();for(var image:images(id))byId.put(Maps.text(image.get("id")),image);
    for(String group:List.of("assets","previews"))for(String slot:new ArrayList<>(map(def.get(group)).keySet())){var image=byId.get(Maps.text(map(def.get(group)).get(slot)));String path=group+"/"+slot.replace('.','-')+("image/jpeg".equals(image.get("contentType"))?".jpg":".png");entries.put(path,readImage(image));map(def.get(group)).put(slot,path);}
    // Export inherited art too, so a round trip is independent of future preset artwork changes.
    for(String slot:contract.slots().keySet())if(!map(def.get("assets")).containsKey(slot)){String path="assets/"+slot.replace('.','-')+".png";entries.put(path,resources.builtin(Maps.text(def.get("basePreset")),slot));map(def.get("assets")).put(slot,path);}
    entries.put("theme.json",json.write(def).getBytes(StandardCharsets.UTF_8));try(var out=new ByteArrayOutputStream();var zip=new ZipOutputStream(out,StandardCharsets.UTF_8)){for(var e:entries.entrySet()){zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();}zip.finish();return out.toByteArray();}catch(IOException e){throw new IllegalStateException("Theme export failed",e);}
  }
  public void validateRestoredConfiguration(boolean present){if(!present){for(String preset:List.of("forest-original-v1","orange-light-v1.3")){var def=contract.normalize(Maps.map("schemaVersion",1,"name",contract.preset(preset).get("name"),"basePreset",preset));jdbc.update("INSERT INTO gcw_appearance_themes(id,name,status,definition,created_by) VALUES(?,?,'published',?,'system')",preset,def.get("name"),json.write(def));}jdbc.update("INSERT INTO gcw_app_config(`key`,value,updated_by) VALUES(?,?,'system') ON DUPLICATE KEY UPDATE value=VALUES(value)",CONFIG_KEY,json.write(Maps.map("themeId","forest-original-v1","version",System.currentTimeMillis())));}else{var active=config(false);if(!"published".equals(row(Maps.text(active.get("themeId")),false).get("status")))throw invalid("backup","当前皮肤必须是已发布版本。");for(var theme:jdbc.queryForList("SELECT * FROM gcw_appearance_themes")){var converted=Maps.camelMap(theme);checkReferences(Maps.text(converted.get("id")),definition(converted),false);}active.put("version",Math.max(System.currentTimeMillis(),Maps.longValue(active.get("version"))+1));jdbc.update("UPDATE gcw_app_config SET value=? WHERE `key`=?",json.write(active),CONFIG_KEY);jdbc.update("UPDATE gcw_appearance_themes SET preview_revision=NULL,preview_hash=NULL");}}
}
