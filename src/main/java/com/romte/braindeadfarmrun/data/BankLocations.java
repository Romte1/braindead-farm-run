package com.romte.braindeadfarmrun.data;

import java.util.List;
import java.util.Locale;

/** Known bank stops used when a run has to be split into two inventory parts. */
public final class BankLocations
{
	private static final List<BankStop> BANKS = List.of(
		new BankStop("Varrock East bank", 3253, 3420, 0),
		new BankStop("Lumbridge Castle bank (top floor)", 3208, 3220, 2),
		new BankStop("Falador West bank", 2946, 3369, 0),
		new BankStop("Falador East bank", 3013, 3355, 0),
		new BankStop("Catherby bank", 2809, 3441, 0),
		new BankStop("Ardougne North bank", 2615, 3332, 0),
		new BankStop("Ardougne South bank", 2655, 3283, 0),
		new BankStop("Port Phasmatys bank", 3688, 3461, 0),
		new BankStop("Hosidius kitchen bank", 1673, 3573, 0),
		new BankStop("Farming Guild bank", 1252, 3740, 0),
		new BankStop("Grand Tree bank", 2445, 3425, 0),
		new BankStop("Lletya bank", 2352, 3163, 0),
		new BankStop("Civitas illa Fortis bank", 1655, 3115, 0),
		new BankStop("Fossil Island bank", 3740, 3805, 0),
		new BankStop("Mos Le'Harmless bank", 3676, 3500, 0),
		new BankStop("Seers' Village bank", 2725, 3493, 0),
		new BankStop("Yanille bank", 2612, 3092, 0),
		new BankStop("Edgeville bank", 3097, 3496, 0),
		new BankStop("Al Kharid bank", 3269, 3167, 0)
	);

	private BankLocations()
	{
	}

	public static BankStop byName(String name)
	{
		if (name == null)
		{
			return null;
		}
		String lower = name.toLowerCase(Locale.ROOT);
		for (BankStop bank : BANKS)
		{
			if (bank.getName().toLowerCase(Locale.ROOT).equals(lower))
			{
				return bank;
			}
		}
		return null;
	}

	public static BankStop nearest(int x, int y, int plane)
	{
		BankStop best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (BankStop bank : BANKS)
		{
			int distance = distance(bank.getX(), bank.getY(), x, y);
			if (bank.getPlane() != plane)
			{
				distance += 1000;
			}
			if (distance < bestDistance)
			{
				bestDistance = distance;
				best = bank;
			}
		}
		return best;
	}

	private static int distance(int x1, int y1, int x2, int y2)
	{
		return Math.max(Math.abs(x1 - x2), Math.abs(y1 - y2));
	}
}
