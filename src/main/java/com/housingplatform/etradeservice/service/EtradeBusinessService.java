package com.housingplatform.etradeservice.service;

import com.housingplatform.etradeservice.api.BusinessNotFoundException;
import com.housingplatform.etradeservice.api.InvalidTinException;
import com.housingplatform.etradeservice.client.EtradeClient;
import com.housingplatform.etradeservice.client.EtradeLicenceResponse;
import com.housingplatform.etradeservice.client.EtradeRegistrationResponse;
import com.housingplatform.etradeservice.config.CacheConfig;
import com.housingplatform.etradeservice.config.EtradeProperties;
import com.housingplatform.etradeservice.dto.EtradeBusinessDetails;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/** TIN validation, caching of the upstream record, and mapping to the public shape. */
@Service
@RequiredArgsConstructor
public class EtradeBusinessService {

  /** Ethiopian TINs are ten digits. */
  private static final Pattern TIN = Pattern.compile("\\d{10}");

  private final EtradeProperties properties;
  private final EtradeClient client;
  private final EtradeBusinessMapper mapper;
  private final EtradeRegistrationCache cache;

  public EtradeBusinessDetails getBusinessDetails(String tin, boolean includePhotos) {
    String normalized = normalizeTin(tin);
    return cache
        .fetch(normalized)
        .map(
            r ->
                mapper.toDetails(
                    r, cache.licences(normalized, r), sourceUrl(normalized), includePhotos))
        .orElseThrow(() -> new BusinessNotFoundException(normalized));
  }

  /** Strips separators and validates the ten-digit shape. */
  public static String normalizeTin(String tin) {
    if (tin == null) {
      throw new InvalidTinException("TIN is required");
    }
    String digits = tin.replaceAll("[\\s\\-/.]", "");
    if (!TIN.matcher(digits).matches()) {
      throw new InvalidTinException("TIN must be exactly 10 digits, e.g. 0081723672");
    }
    return digits;
  }

  private String sourceUrl(String tin) {
    String base = properties.getBaseUrl();
    if (base.endsWith("/")) {
      base = base.substring(0, base.length() - 1);
    }
    return base + "/business-license-checker?tin=" + tin;
  }

  /**
   * Cached upstream access as its own bean so the {@code @Cacheable} proxy is hit (a self-call
   * would bypass it). Misses are not cached so a newly registered trader appears on the next call.
   */
  @Slf4j
  @Service
  @RequiredArgsConstructor
  public static class EtradeRegistrationCache {
    private final EtradeClient client;
    private final EtradeProperties properties;

    @Cacheable(cacheNames = CacheConfig.BUSINESSES, key = "#tin", unless = "#result == null")
    public Optional<EtradeRegistrationResponse> fetch(String tin) {
      return client.findRegistrationByTin(tin);
    }

    /**
     * Every licence of the trader as eTrade itself describes it, by licence number. A licence
     * eTrade would not answer for is left out: its status is then worked out from its dates, and
     * the lookup of the trader still succeeds. Nothing is kept when none answered, so the next call
     * asks again.
     */
    @Cacheable(cacheNames = CacheConfig.LICENCES, key = "#tin", unless = "#result.isEmpty()")
    public Map<String, EtradeLicenceResponse> licences(
        String tin, EtradeRegistrationResponse registration) {
      List<String> numbers =
          registration.businesses() == null
              ? List.of()
              : registration.businesses().stream()
                  .filter(Objects::nonNull)
                  .map(EtradeRegistrationResponse.Business::licenceNumber)
                  .filter(n -> n != null && !n.isBlank())
                  .map(String::trim)
                  .distinct()
                  .toList();
      if (numbers.isEmpty()) {
        return Map.of();
      }
      Map<String, EtradeLicenceResponse> found = new ConcurrentHashMap<>();
      ExecutorService pool =
          Executors.newFixedThreadPool(
              Math.max(1, Math.min(properties.getLicenceLookups(), numbers.size())));
      try {
        List<Callable<Void>> lookups =
            numbers.stream()
                .<Callable<Void>>map(
                    number ->
                        () -> {
                          try {
                            client.findLicence(tin, number).ifPresent(l -> found.put(number, l));
                          } catch (RuntimeException e) {
                            log.warn(
                                "eTrade gave no details of licence {} of TIN {}: {}",
                                number,
                                tin,
                                e.getMessage());
                          }
                          return null;
                        })
                .toList();
        pool.invokeAll(lookups);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        pool.shutdownNow();
      }
      return Map.copyOf(found);
    }
  }
}
