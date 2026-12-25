package com.housingplatform.etradeservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * A trader's registration on the Ministry of Trade eTrade portal, looked up by TIN. One TIN has one
 * registration (the legal person) and zero or more licensed businesses under it.
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EtradeBusinessDetails(
    String tin,
    String businessName,
    String businessNameAmharic,
    EtradeLegalCondition legalCondition,
    /** Commercial registration number, e.g. {@code AA/LK/14/1/3631426/2016}. */
    String registrationNumber,
    LocalDate registrationDate,
    /**
     * The same day in the Ethiopian calendar, day/month/year, as eTrade's Amharic page shows it
     * (e.g. {@code 23/11/2010}). Every {@code LocalDate} here is Gregorian.
     */
    String registrationDateEthiopian,
    /** Upstream date text, kept when it could not be parsed as a Gregorian date. */
    String registrationDateRaw,
    BigDecimal paidUpCapital,
    List<Associate> associates,
    List<LicensedBusiness> businesses,
    /** Where the trader is registered: the address of a licence in force, else of any licence. */
    Address address,
    /** True when eTrade counts at least one licence as active today. */
    boolean hasActiveLicense,
    /** When the record was fetched from eTrade (responses are cached for a while). */
    Instant fetchedAt,
    /** The public page a human can open to see the same record. */
    String sourceUrl) {

  /** Manager / owner / shareholder listed on the registration. */
  @Builder
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Associate(
      String name,
      String nameAmharic,
      String position,
      String mobilePhone,
      String regularPhone,
      /**
       * JPEG as a {@code data:image/jpeg;base64,...} URL; only present when photos were requested.
       */
      String photoDataUrl) {}

  @Builder
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record LicensedBusiness(
      /** eTrade's business id (a GUID). */
      String id,
      String tradeName,
      String tradeNameAmharic,
      /** Business licence number, e.g. {@code YK/AA/14/672/5990336/2016}. */
      String licenseNumber,
      LocalDate dateRegistered,
      String dateRegisteredEthiopian,
      String dateRegisteredRaw,
      /** Day the licence must next be renewed by. */
      LocalDate renewalDate,
      String renewalDateEthiopian,
      String renewalDateRaw,
      /** Start of the current licence period. */
      LocalDate renewedFrom,
      String renewedFromEthiopian,
      String renewedFromRaw,
      /** End of the current licence period. */
      LocalDate renewedTo,
      /** E.g. {@code 30/10/2018}: Sene 30, the end of the Ethiopian budget year. */
      String renewedToEthiopian,
      String renewedToRaw,
      LicenseStatus licenseStatus,
      /**
       * eTrade's own word for the licence, e.g. {@code CAN_RENEW_WITHOUT_FINE}, {@code IS_BLOCKED};
       * absent when eTrade did not answer for this licence and the status came from its dates.
       */
      String etradeStatus,
      /** The same in eTrade's sentence, e.g. "Is active, needs to be renewed". */
      String statusDescription,
      BigDecimal capital,
      Address address,
      List<Sector> sectors) {}

  /** A licence's address as eTrade holds it. */
  @Builder
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Address(
      String region,
      String zone,
      String woreda,
      String kebele,
      String houseNumber,
      String mobilePhone,
      String regularPhone) {}

  /** Line(s) of business the licence covers, as eTrade sub-group codes. */
  public record Sector(Integer code, String description) {}

  public enum LicenseStatus {
    /** eTrade counts it as active (a licence stays so through its renewal period). */
    ACTIVE,
    /** Not in force: not renewed, closed or blocked ({@code etradeStatus} says which). */
    EXPIRED,
    /** The licence period starts in the future. */
    NOT_YET_VALID,
    /** eTrade did not say, and the dates do not settle it. */
    UNKNOWN
  }
}
