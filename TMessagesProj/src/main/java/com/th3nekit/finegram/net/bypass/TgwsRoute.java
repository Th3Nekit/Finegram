/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class TgwsRoute {

    static final class Candidate {
        final String base;
        final String host;

        Candidate(String base, String host) {
            this.base = base;
            this.host = host;
        }
    }

    private static final int MEASURE_TIMEOUT_MS = 2500;
    private static final int MEASURE_DOMAIN_LIMIT = 3;
    private static final long BUSY_COOLDOWN_MS = 20_000L;
    private static final long BUSY_COOLDOWN_MAX_MS = 120_000L;
    private static final long FAIL_COOLDOWN_MS = 10_000L;

    private static final Map<Integer, String> preferredDomainByDc = new ConcurrentHashMap<>();
    private static final Map<String, long[]> cooldown = new ConcurrentHashMap<>();

    private TgwsRoute() {
    }

    static List<String> buildCandidates(int dc) {
        TgwsDomains.refreshIfStale();
        List<String> pool = TgwsDomains.ordered();
        if (pool.isEmpty()) {
            return Collections.emptyList();
        }
        String preferred = preferredDomainByDc.get(dc);
        List<String> ready = new ArrayList<>(pool.size());
        List<String> paused = new ArrayList<>(2);
        List<String> rest = new ArrayList<>(pool.size());
        if (preferred != null && pool.contains(preferred)) {
            if (inCooldown(preferred)) {
                paused.add(preferred);
            } else {
                ready.add(preferred);
            }
        }
        for (String d : pool) {
            if (d.equals(preferred)) {
                continue;
            }
            if (inCooldown(d)) {
                paused.add(d);
            } else {
                rest.add(d);
            }
        }
        if (rest.size() > 1) {
            Collections.shuffle(rest, ThreadLocalRandom.current());
        }
        ready.addAll(rest);
        ready.addAll(paused);
        return ready;
    }

    static List<Candidate> candidateHosts(int dc) {
        List<String> bases = buildCandidates(dc);
        List<Candidate> out = new ArrayList<>(bases.size());
        for (String base : bases) {
            out.add(new Candidate(base, TgwsDomains.hostFor(base, dc)));
        }
        return out;
    }

    static void markPreferred(int dc, String base) {
        if (base == null || base.isEmpty()) {
            return;
        }
        cooldown.remove(base);
        preferredDomainByDc.put(dc, base);
    }

    static void recordFailure(String domain, int status) {
        if (domain == null || domain.isEmpty()) {
            return;
        }
        long[] state = cooldown.get(domain);
        long strikes = state == null ? 0L : state[1];
        if (status == 429) {
            strikes++;
            pause(domain, Math.min(BUSY_COOLDOWN_MAX_MS, BUSY_COOLDOWN_MS * strikes), strikes);
        } else {
            pause(domain, FAIL_COOLDOWN_MS, strikes);
        }
    }

    static boolean isPaused(String domain) {
        return domain != null && inCooldown(domain);
    }

    static void penalizeStalled(String domain) {
        if (domain != null && !domain.isEmpty()) {
            preferredDomainByDc.values().removeIf(domain::equals);
            pause(domain, FAIL_COOLDOWN_MS, 0L);
        }
    }

    static void clearCooldowns() {
        cooldown.clear();
    }

    static void forgetNetwork() {
        cooldown.clear();
        preferredDomainByDc.clear();
        FlowsealWs.forgetNetwork();
    }

    public static int measure(int dc) {
        final int direct = FlowsealWs.measure(dc);
        if (direct > 0) {
            return direct;
        }
        List<String> domains = buildCandidates(dc);
        int tried = 0;
        for (String base : domains) {
            if (tried++ >= MEASURE_DOMAIN_LIMIT) {
                break;
            }
            String host = TgwsDomains.hostFor(base, dc);
            int rtt = FlowsealH2.probe(host, MEASURE_TIMEOUT_MS);
            if (rtt > 0) {
                markPreferred(dc, base);
                return rtt;
            }
        }
        return -1;
    }

    private static boolean inCooldown(String domain) {
        long[] state = cooldown.get(domain);
        if (state == null) {
            return false;
        }
        if (System.nanoTime() >= state[0]) {
            state[0] = 0L;
            return false;
        }
        return true;
    }

    private static void pause(String key, long millis, long strikes) {
        cooldown.put(key, new long[]{
                System.nanoTime() + millis * 1_000_000L, strikes});
    }
}
