package com.growthclub.qa;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class QaScheduling {

  private final QaService qa;

  public QaScheduling(QaService qa) {
    this.qa = qa;
  }

  @Scheduled(fixedDelayString = "${app.qa.notification-delay:30000}")
  public void notifications() {
    qa.dispatch();
  }
}
