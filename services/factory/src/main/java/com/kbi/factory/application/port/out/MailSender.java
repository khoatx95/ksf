package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.MailMessage;

/** Hands a mail to the mail server. */
public interface MailSender {

  /** Sends the mail, or fails with a mail delivery error. */
  void send(MailMessage message);
}
