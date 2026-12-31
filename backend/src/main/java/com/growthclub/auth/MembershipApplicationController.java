package com.growthclub.auth;

import com.growthclub.common.ApiResponse;
import com.growthclub.common.ApiException;
import com.growthclub.service.MembershipApplicationService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.List;

@RestController
public class MembershipApplicationController {
  private final MembershipApplicationService service;
  public MembershipApplicationController(MembershipApplicationService service){this.service=service;}
  public record SessionRequest(String pendingToken) {}
  public record WithdrawRequest(String pendingToken,Long version) {}
  @PostMapping("/auth/wechat/membership-applications")
  public ApiResponse<Map<String,Object>> submit(@RequestBody Map<String,Object> body){return ApiResponse.success(service.submit(String.valueOf(body.get("pendingToken")),body));}
  @PostMapping("/auth/wechat/membership-applications/current")
  public ApiResponse<Map<String,Object>> current(@RequestBody SessionRequest body){return ApiResponse.success(service.current(body.pendingToken()));}
  @PostMapping("/auth/wechat/membership-applications/{id}/withdraw")
  public ApiResponse<Map<String,Object>> withdraw(@PathVariable long id,@RequestBody WithdrawRequest body){
    if(body.version()==null||body.version()<0)throw ApiException.badRequest("invalid_input","请提供当前申请版本。");
    return ApiResponse.success(service.withdraw(body.pendingToken(),id,body.version()));
  }
  @GetMapping("/admin/membership-applications")
  public ApiResponse<Map<String,Object>> list(@RequestParam(defaultValue="PENDING") String status,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(service.list(status,search,page,size));}
  @GetMapping("/admin/membership-applications/candidates")
  public ApiResponse<List<Map<String,Object>>> candidates(@RequestParam(defaultValue="") String search){return ApiResponse.success(service.candidates(search));}
  @GetMapping("/admin/membership-applications/{id}")
  public ApiResponse<Map<String,Object>> detail(@PathVariable long id){return ApiResponse.success(service.detail(id));}
  @PostMapping("/admin/membership-applications/{id}/review")
  public ApiResponse<Map<String,Object>> review(@PathVariable long id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.review(id,body));}
}
