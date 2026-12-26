package com.kbi.etl.adapter.out.client;

import java.net.InetAddress;

/** Which addresses belong to the public internet; everything else leads inside a network. */
public final class PublicAddresses {

  private PublicAddresses() {}

  /** Whether the address is public. */
  public static boolean contain(InetAddress address) {
    if (address.isAnyLocalAddress()
        || address.isLoopbackAddress()
        || address.isLinkLocalAddress()
        || address.isSiteLocalAddress()
        || address.isMulticastAddress()) {
      return false;
    }
    byte[] bytes = address.getAddress();
    return bytes.length == 4 ? isPublicV4(bytes) : isPublicV6(bytes);
  }

  private static boolean isPublicV4(byte[] bytes) {
    int first = bytes[0] & 0xff;
    int second = bytes[1] & 0xff;
    // 0/8, shared 100.64/10, benchmarking 198.18/15 and everything from 224/4 on.
    return first != 0
        && !(first == 100 && second >= 64 && second < 128)
        && !(first == 198 && (second == 18 || second == 19))
        && first < 224;
  }

  private static boolean isPublicV6(byte[] bytes) {
    // Unique local fc00::/7, and the NAT64 prefix, which can carry a private IPv4 address.
    boolean uniqueLocal = (bytes[0] & 0xfe) == 0xfc;
    boolean translated =
        bytes[0] == 0
            && (bytes[1] & 0xff) == 0x64
            && (bytes[2] & 0xff) == 0xff
            && (bytes[3] & 0xff) == 0x9b;
    return !uniqueLocal && !translated;
  }
}
