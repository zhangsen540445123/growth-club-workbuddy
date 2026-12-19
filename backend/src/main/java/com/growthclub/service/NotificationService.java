package com.growthclub.service;

import com.growthclub.mapper.NotificationMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class NotificationService {
  private final NotificationMapper mapper;
  public NotificationService(NotificationMapper mapper) { this.mapper = mapper; }
  public void send(String userId, String title, String body, String kind, String targetType, String targetId) {
    mapper.insert(userId, title, body, kind, targetType, targetId);
  }
}
