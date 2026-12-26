package com.kbi.etl.adapter.out.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which addresses count as public. */
class PublicAddressesTest {

  @Test
  void knowsPrivateAndSpecialRanges() throws Exception {
    for (String inside :
        List.of(
            "0.0.0.0",
            "0.1.2.3",
            "127.0.0.1",
            "10.1.2.3",
            "172.16.0.1",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "198.18.0.1",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "::",
            "fe80::1",
            "fc00::1",
            "fd12::1",
            "64:ff9b::a00:1",
            "::ffff:10.0.0.1")) {
      assertThat(PublicAddresses.contain(InetAddress.getByName(inside))).as(inside).isFalse();
    }
    for (String outside :
        List.of("8.8.8.8", "100.128.0.1", "198.17.0.1", "172.32.0.1", "2606:4700::1")) {
      assertThat(PublicAddresses.contain(InetAddress.getByName(outside))).as(outside).isTrue();
    }
    assertThat(new DnsHostInspector().isPublic("no-such-host.invalid")).isFalse();
    assertThat(new DnsHostInspector().isPublic("localhost")).isFalse();
  }
}
