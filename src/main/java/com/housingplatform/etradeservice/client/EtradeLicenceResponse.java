package com.housingplatform.etradeservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Wire format of {@code GET /api/BusinessMain/GetBusinessByLicenseNo?LicenseNo=&Tin=&Lang=} on
 * etrade.gov.et: what the portal's licence checker shows when one licence is opened. It carries
 * what the registration record lacks: eTrade's own status of the licence, its address and its
 * capital. The manager's photo is never read here (it is on the registration record).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EtradeLicenceResponse(
    @JsonProperty("MainGuid") String mainGuid,
    @JsonProperty("LicenceNumber") String licenceNumber,
    @JsonProperty("Status") String status,
    @JsonProperty("StatusDescription") String statusDescription,
    @JsonProperty("Capital") String capital,
    @JsonProperty("AssociateShortInfos") List<Associate> associates,
    @JsonProperty("AddressInfo") Address address,
    @JsonProperty("CancellationDate") String cancellationDate) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Associate(
      @JsonProperty("Position") String position,
      @JsonProperty("ManagerName") String managerName,
      @JsonProperty("ManagerNameEng") String managerNameEnglish,
      @JsonProperty("MobilePhone") String mobilePhone,
      @JsonProperty("RegularPhone") String regularPhone) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Address(
      @JsonProperty("Region") String region,
      @JsonProperty("Zone") String zone,
      @JsonProperty("Woreda") String woreda,
      @JsonProperty("Kebele") String kebele,
      @JsonProperty("HouseNo") String houseNumber,
      @JsonProperty("MobilePhone") String mobilePhone,
      @JsonProperty("RegularPhone") String regularPhone) {}
}
