package com.raysi.pharmaflow.tenant.service;

import com.raysi.pharmaflow.tenant.dto.TenantDtos;
import com.raysi.pharmaflow.tenant.repository.UserAccountRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe double-hashed Bloom Filter (1,440,000 bits, k=10, < 0.1% FP at 100k usernames)
 * backed by authoritative case-insensitive PostgreSQL checks.
 */
@Service
public class UsernameAvailabilityService {

    public static final int BIT_SIZE = 1_440_000;
    public static final int HASH_COUNT = 10;
    private static final long FNV1A_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV1A_PRIME = 0x100000001b3L;
    private static final Set<String> RESERVED_USERNAMES = Set.of(
            "root", "system", "superadmin", "administrator", "support", "pharmaflow"
    );

    private final UserAccountRepository userAccountRepository;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final byte[] bitset = new byte[BIT_SIZE / 8];
    private long seededCount = 0;

    public UsernameAvailabilityService(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
    }

    @PostConstruct
    public void warmup() {
        List<String> existing = userAccountRepository.findAllNormalizedUsernames();
        lock.writeLock().lock();
        try {
            for (String username : existing) {
                addNormalizedLocked(username);
            }
            for (String reserved : RESERVED_USERNAMES) {
                addNormalizedLocked(reserved);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void registerUsername(String username) {
        String normalized = normalize(username);
        if (normalized.isEmpty()) {
            return;
        }
        lock.writeLock().lock();
        try {
            addNormalizedLocked(normalized);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean mightContain(String rawUsername) {
        String normalized = normalize(rawUsername);
        if (normalized.isEmpty()) {
            return false;
        }
        int[] positions = computeBitPositions(normalized);
        lock.readLock().lock();
        try {
            for (int pos : positions) {
                if ((bitset[pos >>> 3] & (1 << (pos & 7))) == 0) {
                    return false;
                }
            }
            return true;
        } finally {
            lock.readLock().unlock();
        }
    }

    public TenantDtos.UsernameBloomSnapshotDto getBloomSnapshot() {
        lock.readLock().lock();
        try {
            String encoded = Base64.getEncoder().encodeToString(bitset);
            return new TenantDtos.UsernameBloomSnapshotDto(BIT_SIZE, HASH_COUNT, encoded, seededCount);
        } finally {
            lock.readLock().unlock();
        }
    }

    public TenantDtos.UsernameCheckResponse checkUsername(String rawUsername) {
        String normalized = normalize(rawUsername);
        if (normalized.length() < 3 || normalized.length() > 40 || !normalized.matches("^[a-z0-9._-]+$")) {
            return new TenantDtos.UsernameCheckResponse(
                    false,
                    normalized,
                    false,
                    "Use 3–40 lowercase letters, numbers, dots, hyphens, or underscores.",
                    List.of()
            );
        }

        if (RESERVED_USERNAMES.contains(normalized)
                || userAccountRepository.existsGloballyByUsernameIgnoreCase(normalized)) {
            // Ensure filter includes newly detected taken username
            registerUsername(normalized);
            return new TenantDtos.UsernameCheckResponse(
                    false,
                    normalized,
                    true,
                    "Username @" + normalized + " is already taken.",
                    generateSuggestions(normalized)
            );
        }

        return new TenantDtos.UsernameCheckResponse(
                true,
                normalized,
                true,
                "Available",
                List.of()
        );
    }

    private List<String> generateSuggestions(String base) {
        String stem = base.replaceAll("[^a-z0-9_]+", "");
        if (stem.length() > 28) {
            stem = stem.substring(0, 28);
        }
        if (stem.length() < 2) {
            stem = "rxuser";
        }
        List<String> candidates = List.of(
                stem + "_rx",
                stem + "_pharma",
                stem + "01",
                stem + "_care",
                stem + "_pos",
                stem + "24"
        );
        List<String> out = new ArrayList<>(3);
        for (String cand : candidates) {
            if (!RESERVED_USERNAMES.contains(cand)
                    && !userAccountRepository.existsGloballyByUsernameIgnoreCase(cand)) {
                out.add(cand);
                if (out.size() == 3) {
                    break;
                }
            }
        }
        int num = 2;
        while (out.size() < 3 && num < 99) {
            String fallback = stem + num++;
            if (!out.contains(fallback) && !userAccountRepository.existsGloballyByUsernameIgnoreCase(fallback)) {
                out.add(fallback);
            }
        }
        return out;
    }

    private void addNormalizedLocked(String normalized) {
        int[] positions = computeBitPositions(normalized);
        for (int pos : positions) {
            bitset[pos >>> 3] |= (byte) (1 << (pos & 7));
        }
        seededCount++;
    }

    public static int[] computeBitPositions(String normalized) {
        byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
        long h1 = fnv1a64(bytes);
        long h2 = splitMix64(h1) | 1L;
        int[] positions = new int[HASH_COUNT];
        for (int i = 0; i < HASH_COUNT; i++) {
            long combined = h1 + (long) i * h2;
            positions[i] = (int) Long.remainderUnsigned(combined, BIT_SIZE);
        }
        return positions;
    }

    private static long fnv1a64(byte[] bytes) {
        long hash = FNV1A_OFFSET_BASIS;
        for (byte b : bytes) {
            hash ^= (b & 0xffL);
            hash *= FNV1A_PRIME;
        }
        return hash;
    }

    private static long splitMix64(long z) {
        z += 0x9e3779b97f4a7c15L;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
