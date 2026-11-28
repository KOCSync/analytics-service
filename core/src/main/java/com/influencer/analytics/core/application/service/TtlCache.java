package com.influencer.analytics.core.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Cache nhỏ theo khoá, hết hạn sau ttl. Đủ cho 1 replica; đầy thì xoá mục hết hạn, vẫn đầy thì xoá hết. */
final class TtlCache<K, V> {

    private record Entry<V>(V value, Instant expiresAt) {
    }

    private final Map<K, Entry<V>> entries = new ConcurrentHashMap<>();
    private final Duration ttl;
    private final Clock clock;
    private final int maxEntries;

    TtlCache(Duration ttl, Clock clock, int maxEntries) {
        this.ttl = ttl;
        this.clock = clock;
        this.maxEntries = maxEntries;
    }

    Optional<V> get(K key) {
        Entry<V> e = entries.get(key);
        return e != null && clock.instant().isBefore(e.expiresAt()) ? Optional.of(e.value()) : Optional.empty();
    }

    void put(K key, V value) {
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        Instant now = clock.instant();
        if (entries.size() >= maxEntries) {
            entries.values().removeIf(x -> !now.isBefore(x.expiresAt()));
            if (entries.size() >= maxEntries) {
                entries.clear();
            }
        }
        entries.put(key, new Entry<>(value, now.plus(ttl)));
    }
}
