package com.romte.braindeadfarmrun.data;

import java.util.Locale;

/**
 * Maps the transport lines returned by Shortest Path to the item that makes the line possible.
 * Spell transports return {@code null}; they are gated by the spellbook and runes, not by an
 * inventory item.
 */
public final class TravelItems
{
	private TravelItems()
	{
	}

	public static String itemNameForTransport(String display)
	{
		if (display == null)
		{
			return null;
		}
		String text = display.trim();
		int colon = text.indexOf(':');
		String base = colon > 0 ? text.substring(0, colon).trim() : text;
		String lower = base.toLowerCase(Locale.ROOT);

		if (lower.endsWith(" tablet"))
		{
			String tablet = base.substring(0, base.length() - " tablet".length()).trim();
			String tabletLower = tablet.toLowerCase(Locale.ROOT);
			if (tabletLower.equals("draynor manor"))
			{
				return "Draynor Manor";
			}
			if (tabletLower.equals("fenkenstrain's castle"))
			{
				return "Fenkenstrain's Castle";
			}
			if (tabletLower.equals("harmony island"))
			{
				return "Harmony Island";
			}
			if (tabletLower.equals("teleport to house") || tabletLower.equals("house"))
			{
				return "Teleport to house";
			}
			return tablet + " teleport";
		}

		if (lower.startsWith("ardougne cloak"))
		{
			return "Ardougne cloak";
		}
		if (lower.startsWith("explorer's ring"))
		{
			return "Explorer's ring";
		}
		if (lower.startsWith("skills necklace"))
		{
			return "Skills necklace";
		}
		if (lower.startsWith("kharedst's memoirs"))
		{
			return "Kharedst's memoirs";
		}
		if (lower.startsWith("ring of wealth"))
		{
			return "Ring of wealth";
		}
		if (lower.startsWith("slayer ring"))
		{
			return "Slayer ring";
		}
		if (lower.startsWith("ring of dueling"))
		{
			return "Ring of dueling";
		}
		if (lower.startsWith("games necklace"))
		{
			return "Games necklace";
		}
		if (lower.startsWith("combat bracelet"))
		{
			return "Combat bracelet";
		}
		if (lower.startsWith("amulet of glory"))
		{
			return "Amulet of glory";
		}
		if (lower.startsWith("burning amulet"))
		{
			return "Burning amulet";
		}
		if (lower.startsWith("digsite pendant"))
		{
			return "Digsite pendant";
		}
		if (lower.startsWith("necklace of passage"))
		{
			return "Necklace of passage";
		}
		if (lower.startsWith("xeric's talisman"))
		{
			return "Xeric's talisman";
		}
		if (lower.startsWith("pendant of ates"))
		{
			return "Pendant of ates";
		}
		if (lower.contains("rada's blessing"))
		{
			return "Rada's blessing";
		}
		if (lower.contains("quetzal whistle"))
		{
			return "Quetzal whistle";
		}
		if (lower.startsWith("farming cape"))
		{
			return "Farming cape";
		}
		if (lower.startsWith("royal seed pod"))
		{
			return "Royal seed pod";
		}
		if (lower.startsWith("ectophial"))
		{
			return "Ectophial";
		}
		if (lower.startsWith("icy basalt"))
		{
			return "Icy basalt";
		}
		if (lower.startsWith("stony basalt"))
		{
			return "Stony basalt";
		}
		if (lower.startsWith("teleport crystal"))
		{
			return "Teleport crystal";
		}
		if (lower.startsWith("crystal teleport seed"))
		{
			return "Crystal teleport seed";
		}
		if (lower.startsWith("taverley teleport"))
		{
			return "Taverley teleport";
		}
		if (lower.startsWith("brimhaven teleport"))
		{
			return "Brimhaven teleport";
		}

		// Capitalised "Teleport" transports are spells such as Camelot Teleport,
		// Ardougne Teleport or Civitas illa Fortis Teleport. They have no item requirement.
		if (lower.contains("teleport"))
		{
			return null;
		}
		return null;
	}
}
