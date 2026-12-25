package com.housingplatform.etradeservice.service;

import com.housingplatform.etradeservice.client.EtradeLicenceResponse;
import com.housingplatform.etradeservice.client.EtradeRegistrationResponse;
import com.housingplatform.etradeservice.dto.EtradeBusinessDetails;
import com.housingplatform.etradeservice.dto.EtradeBusinessDetails.LicenseStatus;
import com.housingplatform.etradeservice.dto.EtradeBusinessDetails.LicensedBusiness;
import com.housingplatform.etradeservice.dto.EtradeLegalCondition;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Turns eTrade's wire record into {@link EtradeBusinessDetails}. */
@Component
public class EtradeBusinessMapper {

  /** eTrade's English endpoint formats dates as month/day/year without zero padding. */
  private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("M/d/yyyy");

  /** eTrade's status codes of a licence, as its own licence checker names them. */
  private static final Map<String, String> ETRADE_STATUS =
      Map.of(
          "0", "NEEDS_TO_BE_CLOSED",
          "1", "CAN_RENEW_WITHOUT_FINE",
          "2", "CAN_RENEW_WITH_FINE",
          "3", "NOT_RENEWED",
          "4", "IS_RENEWED",
          "5", "NOT_RENEWED_AND_NOT_IN_RENEWAL_PERIOD",
          "6", "IS_CLOSED",
          "7", "IS_BLOCKED",
          "8", "WRONG_RENEWAL_INFO");

  /** eTrade describes these as "Is active". */
  private static final Set<String> ACTIVE =
      Set.of("CAN_RENEW_WITHOUT_FINE", "CAN_RENEW_WITH_FINE", "IS_RENEWED");

  private static final Set<String> NOT_IN_FORCE =
      Set.of("NEEDS_TO_BE_CLOSED", "NOT_RENEWED", "IS_CLOSED", "IS_BLOCKED");

  private final Clock clock;

  public EtradeBusinessMapper() {
    this(Clock.systemDefaultZone());
  }

  EtradeBusinessMapper(Clock clock) {
    this.clock = clock;
  }

  public EtradeBusinessDetails toDetails(
      EtradeRegistrationResponse src, String sourceUrl, boolean includePhotos) {
    return toDetails(src, Map.of(), sourceUrl, includePhotos);
  }

  /**
   * @param licences each licence as eTrade describes it, by licence number; one that is missing has
   *     its status worked out from its dates
   */
  public EtradeBusinessDetails toDetails(
      EtradeRegistrationResponse src,
      Map<String, EtradeLicenceResponse> licences,
      String sourceUrl,
      boolean includePhotos) {
    LocalDate today = LocalDate.now(clock);
    List<LicensedBusiness> businesses =
        src.businesses() == null
            ? List.of()
            : src.businesses().stream()
                .filter(Objects::nonNull)
                .map(b -> toBusiness(b, detail(licences, b), today))
                .toList();
    List<EtradeBusinessDetails.Associate> associates =
        src.associates() == null
            ? List.of()
            : src.associates().stream()
                .filter(Objects::nonNull)
                .map(a -> toAssociate(a, person(licences, a), includePhotos))
                .toList();
    return EtradeBusinessDetails.builder()
        .tin(trim(src.tin()))
        .businessName(trim(src.businessName()))
        .businessNameAmharic(trim(src.businessNameAmharic()))
        .legalCondition(EtradeLegalCondition.ofCode(src.legalCondition()))
        .registrationNumber(trim(src.registrationNumber()))
        .registrationDate(parseDate(src.registrationDate()))
        .registrationDateEthiopian(ethiopian(parseDate(src.registrationDate())))
        .registrationDateRaw(rawIfUnparseable(src.registrationDate()))
        .paidUpCapital(src.paidUpCapital())
        .associates(associates)
        .businesses(businesses)
        .address(
            businesses.stream()
                .filter(b -> b.address() != null)
                .min(Comparator.comparing(b -> b.licenseStatus() == LicenseStatus.ACTIVE ? 0 : 1))
                .map(LicensedBusiness::address)
                .orElse(null))
        .hasActiveLicense(
            businesses.stream().anyMatch(b -> b.licenseStatus() == LicenseStatus.ACTIVE))
        .fetchedAt(Instant.now(clock))
        .sourceUrl(sourceUrl)
        .build();
  }

  private static EtradeLicenceResponse detail(
      Map<String, EtradeLicenceResponse> licences, EtradeRegistrationResponse.Business b) {
    return b.licenceNumber() == null ? null : licences.get(b.licenceNumber().trim());
  }

  /** The same person on a licence: the registration record leaves the position and phones out. */
  private static EtradeLicenceResponse.Associate person(
      Map<String, EtradeLicenceResponse> licences, EtradeRegistrationResponse.Associate a) {
    return licences.values().stream()
        .filter(l -> l.associates() != null)
        .flatMap(l -> l.associates().stream())
        .filter(Objects::nonNull)
        .filter(
            p ->
                same(p.managerNameEnglish(), a.managerNameEnglish())
                    || same(p.managerName(), a.managerName()))
        .findFirst()
        .orElse(null);
  }

  private static boolean same(String a, String b) {
    return trim(a) != null && trim(a).equalsIgnoreCase(trim(b));
  }

  private static String first(String a, String b) {
    return trim(a) != null ? trim(a) : trim(b);
  }

  private static EtradeBusinessDetails.Associate toAssociate(
      EtradeRegistrationResponse.Associate a,
      EtradeLicenceResponse.Associate onLicence,
      boolean includePhotos) {
    String photo = null;
    if (includePhotos && a.photo() != null && !a.photo().isBlank()) {
      photo = "data:image/jpeg;base64," + a.photo().trim();
    }
    return EtradeBusinessDetails.Associate.builder()
        .name(trim(a.managerNameEnglish()))
        .nameAmharic(trim(a.managerName()))
        .position(first(a.position(), onLicence == null ? null : onLicence.position()))
        .mobilePhone(first(a.mobilePhone(), onLicence == null ? null : onLicence.mobilePhone()))
        .regularPhone(first(a.regularPhone(), onLicence == null ? null : onLicence.regularPhone()))
        .photoDataUrl(photo)
        .build();
  }

  private static LicensedBusiness toBusiness(
      EtradeRegistrationResponse.Business b, EtradeLicenceResponse detail, LocalDate today) {
    String etradeStatus = detail == null ? null : ETRADE_STATUS.get(trim(detail.status()));
    LocalDate from = parseDate(b.renewedFrom());
    LocalDate to = parseDate(b.renewedTo());
    List<EtradeBusinessDetails.Sector> sectors =
        b.subGroups() == null
            ? List.of()
            : b.subGroups().stream()
                .filter(Objects::nonNull)
                .map(s -> new EtradeBusinessDetails.Sector(s.code(), trim(s.description())))
                .toList();
    return LicensedBusiness.builder()
        .id(trim(b.mainGuid()))
        .tradeName(trim(b.tradeName()))
        .tradeNameAmharic(trim(b.tradeNameAmharic()))
        .licenseNumber(trim(b.licenceNumber()))
        .dateRegistered(parseDate(b.dateRegistered()))
        .dateRegisteredEthiopian(ethiopian(parseDate(b.dateRegistered())))
        .dateRegisteredRaw(rawIfUnparseable(b.dateRegistered()))
        .renewalDate(parseDate(b.renewalDate()))
        .renewalDateEthiopian(ethiopian(parseDate(b.renewalDate())))
        .renewalDateRaw(rawIfUnparseable(b.renewalDate()))
        .renewedFrom(from)
        .renewedFromEthiopian(ethiopian(from))
        .renewedFromRaw(rawIfUnparseable(b.renewedFrom()))
        .renewedTo(to)
        .renewedToEthiopian(ethiopian(to))
        .renewedToRaw(rawIfUnparseable(b.renewedTo()))
        .licenseStatus(licenseStatus(etradeStatus, from, to, today))
        .etradeStatus(etradeStatus)
        .statusDescription(detail == null ? null : trim(detail.statusDescription()))
        .capital(detail == null ? null : amount(detail.capital()))
        .address(detail == null ? null : toAddress(detail.address()))
        .sectors(sectors)
        .build();
  }

  /**
   * eTrade's own status decides: a licence stays active through its renewal period, long after the
   * end of the year it was renewed for, so its dates alone call a licence in force expired.
   */
  static LicenseStatus licenseStatus(
      String etradeStatus, LocalDate from, LocalDate to, LocalDate today) {
    if (etradeStatus != null) {
      if (ACTIVE.contains(etradeStatus)) {
        return LicenseStatus.ACTIVE;
      }
      if (NOT_IN_FORCE.contains(etradeStatus)) {
        return LicenseStatus.EXPIRED;
      }
    }
    return licenseStatus(from, to, today);
  }

  /** Without eTrade's word: only what the dates prove. */
  static LicenseStatus licenseStatus(LocalDate from, LocalDate to, LocalDate today) {
    if (to == null) {
      return LicenseStatus.UNKNOWN;
    }
    if (today.isAfter(to)) {
      // Within two years of its end a licence may still be in its renewal period.
      return today.isAfter(to.plusYears(2)) ? LicenseStatus.EXPIRED : LicenseStatus.UNKNOWN;
    }
    if (from != null && today.isBefore(from)) {
      return LicenseStatus.NOT_YET_VALID;
    }
    return LicenseStatus.ACTIVE;
  }

  private static EtradeBusinessDetails.Address toAddress(EtradeLicenceResponse.Address a) {
    if (a == null) {
      return null;
    }
    EtradeBusinessDetails.Address address =
        EtradeBusinessDetails.Address.builder()
            .region(trim(a.region()))
            .zone(trim(a.zone()))
            .woreda(trim(a.woreda()))
            .kebele(trim(a.kebele()))
            .houseNumber(trim(a.houseNumber()))
            .mobilePhone(trim(a.mobilePhone()))
            .regularPhone(trim(a.regularPhone()))
            .build();
    return address.equals(EtradeBusinessDetails.Address.builder().build()) ? null : address;
  }

  /**
   * A Gregorian day in the Ethiopian calendar, day/month/year. eTrade answers in Gregorian dates
   * when asked in English and in Ethiopian dates on its Amharic page; a reader in Ethiopia knows
   * the second.
   */
  static String ethiopian(LocalDate date) {
    if (date == null) {
      return null;
    }
    // Days since the first day of the Ethiopian calendar, in four-year cycles of 1461 days.
    long days = date.toEpochDay() + 2440588L - 1723856L;
    long inCycle = Math.floorMod(days, 1461L);
    long dayOfYear = inCycle % 365 + 365 * (inCycle / 1460);
    long year = 4 * Math.floorDiv(days, 1461L) + inCycle / 365 - inCycle / 1460;
    return (dayOfYear % 30 + 1) + "/" + (dayOfYear / 30 + 1) + "/" + year;
  }

  private static BigDecimal amount(String s) {
    try {
      return trim(s) == null ? null : new BigDecimal(trim(s));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** Parses eTrade's {@code M/d/yyyy}; also accepts ISO. Returns null when it cannot. */
  static LocalDate parseDate(String s) {
    if (s == null || s.isBlank()) {
      return null;
    }
    String v = s.trim();
    // Some records carry a time part ("8/30/2024 12:00:00 AM"); keep the date.
    int space = v.indexOf(' ');
    if (space > 0) {
      v = v.substring(0, space);
    }
    try {
      return LocalDate.parse(v, US_DATE);
    } catch (DateTimeParseException ignored) {
      // fall through
    }
    try {
      return LocalDate.parse(v);
    } catch (DateTimeParseException ignored) {
      return null;
    }
  }

  private static String rawIfUnparseable(String s) {
    if (s == null || s.isBlank()) {
      return null;
    }
    return parseDate(s) == null ? s.trim() : null;
  }

  private static String trim(String s) {
    if (s == null) {
      return null;
    }
    String t = s.trim();
    return t.isEmpty() ? null : t;
  }
}
