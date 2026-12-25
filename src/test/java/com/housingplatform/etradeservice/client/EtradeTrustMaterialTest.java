package com.housingplatform.etradeservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.cert.X509Certificate;
import java.util.List;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;

class EtradeTrustMaterialTest {

  /**
   * The portal does not send the certificate that signed its own, so every intermediate it has used
   * must be here. It moved from R3 to R46 on 2026-12-02 and every lookup failed until the new one
   * was added: keep the old ones, add the new.
   */
  @Test
  void bundledIntermediatesAreTheGlobalSignCasThatSignEtradeGovEt() throws Exception {
    List<X509Certificate> certs =
        EtradeTrustMaterial.readPem(new ClassPathResource("etrade/trusted-intermediates.pem"));
    assertThat(certs)
        .extracting(c -> c.getSubjectX500Principal().getName())
        .anySatisfy(n -> assertThat(n).contains("CN=GlobalSign GCC R3 EV TLS CA 2025"))
        .anySatisfy(n -> assertThat(n).contains("CN=GlobalSign GCC R46 EV TLS CA 2025"));
    for (X509Certificate ca : certs) {
      assertThat(ca.getIssuerX500Principal().getName()).contains("CN=GlobalSign");
      assertThat(ca.getBasicConstraints()).as("is a CA certificate").isGreaterThanOrEqualTo(0);
    }
    // An old one may run out; the newest must still be in date, or lookups are about to fail.
    certs.stream()
        .filter(c -> c.getSubjectX500Principal().getName().contains("R46 EV TLS CA 2025"))
        .findFirst()
        .orElseThrow()
        .checkValidity();
  }

  @Test
  void buildsAnSslContextFromTheJdkAnchorsPlusTheBundle() {
    SSLContext ctx =
        EtradeTrustMaterial.sslContextTrusting(
            new DefaultResourceLoader(), "classpath:etrade/trusted-intermediates.pem");
    assertThat(ctx).isNotNull();
    assertThat(ctx.getProtocol()).isEqualTo("TLS");
  }

  @Test
  void aMissingBundleFailsLoudlyAtStartupRatherThanSilentlyTrustingLess() {
    assertThatThrownBy(
            () ->
                EtradeTrustMaterial.sslContextTrusting(
                    new DefaultResourceLoader(), "classpath:etrade/does-not-exist.pem"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("does-not-exist.pem");
  }
}
