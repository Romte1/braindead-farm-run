package com.romte.braindeadfarmrun.runtime;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

/** Small opt-in timing helper for diagnosing client-thread stalls. */
@Slf4j
public final class Perf
{
	private static final long LOG_INTERVAL_MILLIS = 2_000L;
	private static final Map<String, Long> LAST_LOG = new ConcurrentHashMap<>();

	private Perf()
	{
	}

	public static long start()
	{
		return System.nanoTime();
	}

	public static void slow(String label, long startNanos, long thresholdMillis)
	{
		long elapsed = System.nanoTime() - startNanos;
		if (elapsed < thresholdMillis * 1_000_000L)
		{
			return;
		}
		long now = System.currentTimeMillis();
		Long previous = LAST_LOG.get(label);
		if (previous != null && now - previous < LOG_INTERVAL_MILLIS)
		{
			return;
		}
		LAST_LOG.put(label, now);
		log.debug("Perf {} took {} ms", label, elapsed / 1_000_000L);
	}
}
