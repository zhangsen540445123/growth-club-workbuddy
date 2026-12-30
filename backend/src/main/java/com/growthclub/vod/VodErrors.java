package com.growthclub.vod;

import com.growthclub.common.ApiException;

final class VodErrors {
  private VodErrors() {}
  static ApiException unavailable(String code,String message){return new ApiException(503,code,message);}
  static ApiException conflict(String message){return new ApiException(409,"vod_conflict",message);}
  static ApiException invalid(String message){return ApiException.badRequest("invalid_vod",message);}
  static ApiException missing(){return ApiException.notFound("vod_not_found","视频资源或任务不存在。");}
}
