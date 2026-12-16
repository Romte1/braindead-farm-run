package com.romte.braindeadfarmrun.data;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Fixed coin fares for ships and ferries keyed by origin and destination. The table is generated
 * from Shortest Path's ship and boat data so the bank plan can reserve their exact coin cost.
 */
public final class ShipFares
{
	private static volatile Map<String, Integer> fares;

	private ShipFares()
	{
	}

	public static int fare(int originX, int originY, int originPlane, int destinationX,
		int destinationY, int destinationPlane)
	{
		Integer fare = fares().get(key(originX, originY, originPlane, destinationX, destinationY,
			destinationPlane));
		return fare == null ? 0 : fare;
	}

	private static Map<String, Integer> fares()
	{
		Map<String, Integer> local = fares;
		if (local == null)
		{
			synchronized (ShipFares.class)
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

	private static Map<String, Integer> load()
	{
		var stream = ShipFares.class.getResourceAsStream("ship-fares.tsv");
		if (stream == null)
		{
			throw new IllegalStateException("ship-fares.tsv is missing from resources");
		}
		Map<String, Integer> result = new HashMap<>();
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
				if (parts.length < 7)
				{
					continue;
				}
				String key = key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
					Integer.parseInt(parts[2]), Integer.parseInt(parts[3]),
					Integer.parseInt(parts[4]), Integer.parseInt(parts[5]));
				result.put(key, Integer.parseInt(parts[6]));
			}
		}
		catch (Exception ex)
		{
			throw new IllegalStateException("Unable to read ship-fares.tsv", ex);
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
