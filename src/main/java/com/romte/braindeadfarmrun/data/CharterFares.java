package com.romte.braindeadfarmrun.data;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Charter ship fares keyed by origin and destination. The table is generated from Shortest Path's
 * charter ship data so the bank plan can reserve the exact coin cost of each trip.
 */
public final class CharterFares
{
	private static final class Fare
	{
		private final int base;
		private final int half;

		private Fare(int base, int half)
		{
			this.base = base;
			this.half = half;
		}
	}

	private static volatile Map<String, Fare> fares;

	private CharterFares()
	{
	}

	public static int fare(int originX, int originY, int originPlane, int destinationX,
		int destinationY, int destinationPlane, boolean cabinFever)
	{
		Fare fare = fares().get(key(originX, originY, originPlane, destinationX, destinationY,
			destinationPlane));
		if (fare == null)
		{
			return 0;
		}
		return cabinFever && fare.half > 0 ? fare.half : fare.base;
	}

	private static Map<String, Fare> fares()
	{
		Map<String, Fare> local = fares;
		if (local == null)
		{
			synchronized (CharterFares.class)
			{
				local = fares;
				if (local == null)
				{
					local = load();
					fares = local;
				}
			}
		}
		return local;
	}

	private static Map<String, Fare> load()
	{
		var stream = CharterFares.class.getResourceAsStream("charter-fares.tsv");
		if (stream == null)
		{
			throw new IllegalStateException("charter-fares.tsv is missing from resources");
		}
		Map<String, Fare> result = new HashMap<>();
		try (stream)
		{
			String content = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			for (String line : content.split("\\R"))
			{
				if (line.isEmpty() || line.startsWith("#"))
				{
					continue;
				}
				String[] parts = line.trim().split("\\s+");
				if (parts.length < 8)
				{
					continue;
				}
				String key = key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
					Integer.parseInt(parts[2]), Integer.parseInt(parts[3]),
					Integer.parseInt(parts[4]), Integer.parseInt(parts[5]));
				result.put(key, new Fare(Integer.parseInt(parts[6]), Integer.parseInt(parts[7])));
			}
		}
		catch (Exception ex)
		{
			throw new IllegalStateException("Unable to read charter-fares.tsv", ex);
		}
		return result;
	}

	private static String key(int originX, int originY, int originPlane, int destinationX,
		int destinationY, int destinationPlane)
	{
		return originX + "," + originY + "," + originPlane + ">"
			+ destinationX + "," + destinationY + "," + destinationPlane;
	}
}
