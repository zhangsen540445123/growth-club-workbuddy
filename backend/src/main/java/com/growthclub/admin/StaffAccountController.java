package com.growthclub.admin;

import com.growthclub.common.ApiResponse;
import com.growthclub.service.StaffAccountService;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/admin/staff-accounts")
public class StaffAccountController {
  private final StaffAccountService accounts;
  public StaffAccountController(StaffAccountService accounts) { this.accounts=accounts; }
  @GetMapping public ApiResponse<List<Map<String,Object>>> list() { return ApiResponse.success(accounts.list()); }
  @PostMapping public ApiResponse<Map<String,Object>> save(@RequestBody Map<String,Object> input) { return ApiResponse.success(accounts.save(input)); }
}
