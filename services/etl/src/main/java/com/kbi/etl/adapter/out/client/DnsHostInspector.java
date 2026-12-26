package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.port.out.HostInspector;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/** Resolves host names with the system's resolver. */
public final class DnsHostInspector implements HostInspector {

  @Override
  public boolean isPublic(String host) {
    try {
      InetAddress[] addresses = InetAddress.getAllByName(host);
      return addresses.length > 0 && Arrays.stream(addresses).allMatch(PublicAddresses::contain);
    } catch (UnknownHostException e) {
      return false;
    }
  }
}
