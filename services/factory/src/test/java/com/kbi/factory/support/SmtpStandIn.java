package com.kbi.factory.support;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** A mail server on loopback that keeps what it takes, and can be out of order. */
public final class SmtpStandIn {

  private static final SmtpStandIn SHARED = new SmtpStandIn();

  private final ServerSocket server;
  private final List<String> mails = new CopyOnWriteArrayList<>();
  private volatile boolean down;

  private SmtpStandIn() {
    try {
      server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    Thread.ofPlatform().daemon().start(this::serve);
  }

  /** The server shared by the tests of one JVM. */
  public static SmtpStandIn shared() {
    return SHARED;
  }

  /** The port it listens on. */
  public int port() {
    return server.getLocalPort();
  }

  /** Every mail taken so far, headers and text. */
  public List<String> mails() {
    return List.copyOf(mails);
  }

  /** While down, the server turns every connection away. */
  public void down(boolean outOfOrder) {
    down = outOfOrder;
  }

  private void serve() {
    while (!server.isClosed()) {
      try (Socket socket = server.accept()) {
        talk(socket);
      } catch (IOException e) {
        // The client went away; the next one is served.
      }
    }
  }

  private void talk(Socket socket) throws IOException {
    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
    PrintWriter out = new PrintWriter(socket.getOutputStream(), false, UTF_8);
    if (down) {
      reply(out, "421 out of order");
      return;
    }
    reply(out, "220 stand-in");
    for (String line = in.readLine(); line != null; line = in.readLine()) {
      if (line.startsWith("DATA")) {
        reply(out, "354 go on");
        StringBuilder mail = new StringBuilder();
        for (String text = in.readLine(); text != null && !".".equals(text); text = in.readLine()) {
          mail.append(text).append('\n');
        }
        mails.add(mail.toString());
        reply(out, "250 taken");
      } else if (line.startsWith("QUIT")) {
        reply(out, "221 bye");
        return;
      } else {
        reply(out, "250 ok");
      }
    }
  }

  private static void reply(PrintWriter out, String line) {
    out.print(line + "\r\n");
    out.flush();
  }
}
