package com.romte.braindeadfarmrun.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TravelItemsTest
{
	@Test
	public void mapsItemTransportsToTheirItems()
	{
		assertEquals("Ardougne cloak", TravelItems.itemNameForTransport("Ardougne cloak 2"));
		assertEquals("Explorer's ring", TravelItems.itemNameForTransport("Explorer's ring 2"));
		assertEquals("Skills necklace",
			TravelItems.itemNameForTransport("Skills necklace: Fishing Guild"));
		assertEquals("Kharedst's memoirs",
			TravelItems.itemNameForTransport("Kharedst's memoirs: Lunch by the Lancalliums"));
		assertEquals("Draynor Manor", TravelItems.itemNameForTransport("Draynor Manor tablet"));
		assertEquals("Fenkenstrain's Castle",
			TravelItems.itemNameForTransport("Fenkenstrain's Castle tablet"));
		assertEquals("Harmony Island", TravelItems.itemNameForTransport("Harmony island tablet"));
		assertEquals("Salve Graveyard teleport",
			TravelItems.itemNameForTransport("Salve Graveyard tablet"));
		assertEquals("Teleport to house",
			TravelItems.itemNameForTransport("Teleport to house tablet"));
		assertEquals("Varrock teleport", TravelItems.itemNameForTransport("Varrock tablet"));
		assertEquals("Icy basalt", TravelItems.itemNameForTransport("Icy basalt"));
		assertEquals("Stony basalt", TravelItems.itemNameForTransport("Stony basalt"));
		assertEquals("Ectophial", TravelItems.itemNameForTransport("Ectophial"));
		assertEquals("Farming cape", TravelItems.itemNameForTransport("Farming cape"));
		assertEquals("Teleport crystal", TravelItems.itemNameForTransport("Teleport crystal"));
		assertEquals("Crystal teleport seed",
			TravelItems.itemNameForTransport("Crystal teleport seed"));
		assertEquals("Taverley teleport", TravelItems.itemNameForTransport("Taverley teleport"));
		assertEquals("Brimhaven teleport", TravelItems.itemNameForTransport("Brimhaven teleport"));
	}

	@Test
	public void spellTransportsHaveNoItemRequirement()
	{
		assertNull(TravelItems.itemNameForTransport("Camelot Teleport"));
		assertNull(TravelItems.itemNameForTransport("Ardougne Teleport"));
		assertNull(TravelItems.itemNameForTransport("Civitas illa Fortis Teleport"));
		assertNull(TravelItems.itemNameForTransport("Fishing Guild Teleport"));
		assertNull(TravelItems.itemNameForTransport("Walk"));
		assertNull(TravelItems.itemNameForTransport(null));
	}

	@Test
	public void mapsRadaBlessingTransport()
	{
		assertEquals("Rada's blessing",
			TravelItems.itemNameForTransport("Rada's blessing: Kourend Woodland"));
		assertEquals("Rada's blessing",
			TravelItems.itemNameForTransport("Rada's blessing: Mount Karuulm"));
	}

	@Test
	public void tabletNamesAreCanonicalisedForTheSupplyPlanner()
	{
		assertEquals("Falador teleport", TravelItems.itemNameForTransport("Falador tablet"));
		assertEquals("Lumbridge teleport", TravelItems.itemNameForTransport("Lumbridge tablet"));
		assertEquals("Camelot teleport", TravelItems.itemNameForTransport("Camelot tablet"));
		assertEquals("Kourend castle teleport",
			TravelItems.itemNameForTransport("Kourend castle tablet"));
	}
}
