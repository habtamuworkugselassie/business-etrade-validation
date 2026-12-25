package com.housingplatform.etradeservice.client;

import java.util.Optional;

/** Thin port over the eTrade registration API; see {@link EtradeRestClient}. */
public interface EtradeClient {

  /**
   * Fetches the registration record for a TIN.
   *
   * @param tin a normalized 10-digit TIN
   * @return the record, or empty when eTrade knows no trader with that TIN (HTTP 204)
   * @throws com.housingplatform.etradeservice.EtradeUnavailableException on transport or upstream
   *     errors
   */
  Optional<EtradeRegistrationResponse> findRegistrationByTin(String tin);

  /**
   * Fetches one licence of a trader: eTrade's own status of it, its address and its capital.
   *
   * @return the licence, or empty when eTrade knows none with that number under that TIN
   * @throws com.housingplatform.etradeservice.EtradeUnavailableException on transport or upstream
   *     errors
   */
  default Optional<EtradeLicenceResponse> findLicence(String tin, String licenceNumber) {
    return Optional.empty();
  }
}
