package com.romte.braindeadfarmrun.runtime;

import lombok.extern.slf4j.Slf4j;

/** Small opt-in timing helper for diagnosing client-thread stalls. */
@Slf4j
public final class Perf
{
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
		if (elapsed >= thresholdMillis * 1_000_000L)
		{
			log.debug("Perf {} took {} ms", label, elapsed / 1_000_000L);
		}
	}
}
