package com.kbi.factory.adapter.out.mail;

import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.application.port.out.MailSender;
import com.kbi.factory.domain.exception.MailDeliveryException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Sends plain text mails through the configured server, within its timeouts (DEC-013 K4). */
public final class SmtpMailSender implements MailSender {

  private final JavaMailSender mail;
  private final String from;

  /** Sends as {@code from}. */
  public SmtpMailSender(JavaMailSender mail, String from) {
    this.mail = mail;
    this.from = from;
  }

  @Override
  public void send(MailMessage message) {
    SimpleMailMessage out = new SimpleMailMessage();
    out.setFrom(from);
    out.setTo(message.recipient());
    out.setSubject(message.subject());
    out.setText(message.text());
    try {
      mail.send(out);
    } catch (MailException e) {
      throw new MailDeliveryException(e);
    }
  }
}
