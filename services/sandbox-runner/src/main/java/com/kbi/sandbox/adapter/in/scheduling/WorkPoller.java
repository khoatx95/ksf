package com.kbi.sandbox.adapter.in.scheduling;

import com.kbi.sandbox.application.port.in.TakeWorkUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Asks for work again and again; one round at a time. */
public class WorkPoller {

  private final TakeWorkUseCase work;

  /** Polls for the use case. */
  public WorkPoller(TakeWorkUseCase work) {
    this.work = work;
  }

  /** One round. */
  @Scheduled(fixedDelayString = "${sandbox.runner.poll-interval}")
  public void poll() {
    work.takeWork();
  }
}
