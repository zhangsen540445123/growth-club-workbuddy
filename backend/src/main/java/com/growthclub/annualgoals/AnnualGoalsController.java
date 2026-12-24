package com.growthclub.annualgoals;

import com.growthclub.common.ApiResponse;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/member/annual-goals")
public class AnnualGoalsController {
  private final AnnualGoalsService service;
  public AnnualGoalsController(AnnualGoalsService service){this.service=service;}
  @GetMapping public ApiResponse<Map<String,Object>> get(){return ApiResponse.success(service.get());}
}
