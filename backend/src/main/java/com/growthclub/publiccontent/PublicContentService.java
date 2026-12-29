package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.service.AuditService;
import com.growthclub.service.MemberService;
import com.growthclub.security.SecurityUtils;
import com.growthclub.storage.StorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

@Service
public class PublicContentService {
  private final PublicContentMapper mapper;
  private final FileMapper files;
  private final StorageService storage;
  private final MemberService members;
  private final AuditService audit;
  private final JsonSupport json;

  public PublicContentService(PublicContentMapper mapper,FileMapper files,StorageService storage,MemberService members,AuditService audit,JsonSupport json) {
    this.mapper=mapper;this.files=files;this.storage=storage;this.members=members;this.audit=audit;this.json=json;
  }
  public void authorize(){members.requirePermission("manage_public_content");}

  @Transactional(readOnly=true)
  public Map<String,Object> list(boolean admin,String type,String q,int page,int size){
    if(admin)authorize();
    type=type==null||type.isBlank()?null:contentType(type);
    q=q==null||q.isBlank()?null:q.trim();
    if(q!=null&&q.length()>100)throw invalid("搜索词过长。");
    int p=Math.min(Math.max(page,1),100000),s=Math.min(Math.max(size,1),50);
    var rows=mapper.list(admin,type,q,s,(p-1)*s);
    var items=rows.stream().map(r->project(r,admin,false)).toList();
    long total=mapper.count(admin,type,q);
    return Maps.map("items",items,"total",total,"page",p,"size",s,"hasMore",(long)p*s<total);
  }
  @Transactional(readOnly=true)
  public Map<String,Object> detail(long id,boolean admin){
    if(admin)authorize();
    var row=required(mapper.find(id));
    if(!admin&&row.get("published")==null)throw missing();
    return project(row,admin,true);
  }
  @Transactional
  public Map<String,Object> save(Long id,Map<String,Object> input){
    authorize();
    String type=contentType(Maps.text(input.get("type")));
    var draft=normalize(input,false);
    if(id==null){
      var row=Maps.map("type",type,"draft",json.write(draft));mapper.insert(row);id=Maps.longValue(row.get("id"));
    }else{
      var row=required(mapper.lock(id));checkRevision(row,input.get("revision"));
      if(!type.equals(row.get("type")))throw invalid("不能修改内容类型。");
      mapper.save(id,Maps.integer(row.get("revision"),0),json.write(draft));
    }
    replaceRefs(id,"draft",draft);
    log("save_public_content",id);
    return detail(id,true);
  }
  @Transactional
  public Map<String,Object> publish(long id,Object revision,boolean published){
    authorize();var row=required(mapper.lock(id));checkRevision(row,revision);
    mapper.clearRefs(id,"published");
    if(published){
      var draft=normalize(document(row.get("draft")),true);
      mapper.publish(id,Maps.text(draft.get("title")),Maps.text(draft.get("summary")),Maps.integer(draft.get("sort"),0));
      replaceRefs(id,"published",draft);
    }else mapper.unpublish(id);
    log(published?"publish_public_content":"unpublish_public_content",id);
    return detail(id,true);
  }
  @Transactional
  public Map<String,Object> upload(MultipartFile file){
    authorize();
    if(file==null||!Set.of("image/jpeg","image/png","image/webp","image/gif").contains(Objects.toString(file.getContentType(),"")))throw invalid("仅支持 JPG/PNG/WebP/GIF 图片。");
    var stored=storage.store("public-content",file,"private");
    var image=Maps.map("fileId",stored.get("id"));mapper.insertImage(image);
    log("upload_public_image",Maps.longValue(image.get("id")));
    return Maps.map("id",image.get("id"));
  }
  public Map<String,Object> image(long imageId,Long contentId){
    if(contentId==null)authorize();
    else if(mapper.publishedImage(contentId,imageId)==0)throw missing();
    Long fileId=mapper.imageFile(imageId);
    var row=fileId==null?null:files.findById(fileId);
    if(row==null||!"private".equals(row.get("visibility"))||!"public-content".equals(row.get("ownerUserId"))||!"image".equals(row.get("kind")))throw missing();
    return row;
  }
  private Map<String,Object> normalize(Map<String,Object> input,boolean publishing){
    String title=text(input.get("title"),200),summary=text(input.get("summary"),2000);
    if(title.isBlank())throw invalid("请填写标题。");
    Object raw=input.get("blocks");
    if(!(raw instanceof List<?> blocks)||blocks.size()>100)throw invalid("正文最多包含 100 个图文段落。");
    List<Map<String,Object>> clean=new ArrayList<>();
    for(Object o:blocks){
      if(!(o instanceof Map<?,?> b))throw invalid("正文格式无效。");
      if("text".equals(b.get("type")))clean.add(Maps.map("type","text","text",text(b.get("text"),20000)));
      else if("image".equals(b.get("type"))){long imageId=positiveId(b.get("imageId"));requireImage(imageId);clean.add(Maps.map("type","image","imageId",imageId,"caption",text(b.get("caption"),500)));}
      else throw invalid("正文仅支持文字和图片。");
    }
    if(publishing&&clean.stream().noneMatch(b->"image".equals(b.get("type"))||!Maps.text(b.get("text")).isBlank()))throw invalid("发布前请填写完整正文。");
    Long cover=input.get("coverImageId")==null?null:positiveId(input.get("coverImageId"));
    if(cover!=null)requireImage(cover);
    int sort=number(input.getOrDefault("sort",0));
    return Maps.map("title",title,"summary",summary,"sort",sort,"coverImageId",cover,"blocks",clean);
  }
  private void requireImage(long id){
    Long fileId=mapper.imageFile(id);var row=fileId==null?null:files.findById(fileId);
    if(row==null||!"private".equals(row.get("visibility"))||!"public-content".equals(row.get("ownerUserId"))||!"image".equals(row.get("kind")))throw invalid("图片必须通过公开内容上传入口添加。");
  }
  private void replaceRefs(long id,String kind,Map<String,Object> doc){
    mapper.clearRefs(id,kind);for(long imageId:imageIds(doc))mapper.addRef(id,imageId,kind);
  }
  public static Set<Long> imageIds(Map<String,Object> doc){
    Set<Long> ids=new LinkedHashSet<>();
    if(doc.get("coverImageId")!=null)ids.add(positiveId(doc.get("coverImageId")));
    if(doc.get("blocks") instanceof List<?> blocks)for(var b:blocks)if(b instanceof Map<?,?> m&&"image".equals(m.get("type")))ids.add(positiveId(m.get("imageId")));
    return ids;
  }
  private Map<String,Object> project(Map<String,Object> row,boolean admin,boolean full){
    var doc=new LinkedHashMap<>(document(row.get(admin?"draft":"published")));
    if(!full)doc.remove("blocks");
    doc.put("id",row.get("id"));doc.put("type",row.get("type"));doc.put("publishedAt",row.get("publishedAt"));
    if(admin){doc.put("revision",row.get("revision"));doc.put("isPublished",row.get("published")!=null);if(full)doc.put("publishedSnapshot",row.get("published")==null?null:document(row.get("published")));}
    return doc;
  }
  @SuppressWarnings("unchecked") private Map<String,Object> document(Object raw){
    return json.read(raw instanceof byte[] bytes?new String(bytes,java.nio.charset.StandardCharsets.UTF_8):String.valueOf(raw),Map.class,Map.of());
  }
  private void log(String action,long id){var p=SecurityUtils.current();audit.logRequired(p.id(),p.displayName(),action,"gcw_public_contents",String.valueOf(id),null);}
  private static void checkRevision(Map<String,Object> row,Object revision){if(number(revision)!=Maps.integer(row.get("revision"),0))throw new ApiException(409,"version_conflict","内容已被其他人修改，请重新加载后再试。");}
  private static int number(Object raw){try{return Integer.parseInt(String.valueOf(raw));}catch(Exception e){throw invalid("版本号或排序值无效。");}}
  private static long positiveId(Object raw){try{long n=Long.parseLong(String.valueOf(raw));if(n>0)return n;}catch(Exception ignored){}throw invalid("图片编号无效。");}
  private static String text(Object raw,int max){if(raw!=null&&!(raw instanceof String))throw invalid("文字格式无效。");String s=raw==null?"":((String)raw).trim();if(s.length()>max)throw invalid("文字长度超出限制。");return s;}
  private static String contentType(String type){if(!Set.of("course","qa").contains(type))throw invalid("内容类型无效。");return type;}
  private static Map<String,Object> required(Map<String,Object> row){if(row==null)throw missing();return row;}
  private static ApiException missing(){return ApiException.notFound("not_found","内容不存在或已下架。");}
  private static ApiException invalid(String text){return ApiException.badRequest("invalid_input",text);}
}
