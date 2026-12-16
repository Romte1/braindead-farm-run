package com.romte.braindeadfarmrun.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ShipFaresTest
{
	@Test
	public void usesExactShipAndFerryFares()
	{
		assertEquals(30, ShipFares.fare(2683, 3271, 0, 2772, 3234, 0));
		assertEquals(30, ShipFares.fare(2772, 3234, 0, 2683, 3271, 0));
		assertEquals(20, ShipFares.fare(1494, 2985, 0, 1443, 2977, 0));
		assertEquals(1000, ShipFares.fare(2621, 3683, 0, 2544, 3761, 0));
	}

	@Test
	public void returnsZeroForUnknownRoutes()
	{
		assertEquals(0, ShipFares.fare(0, 0, 0, 0, 0, 0));
	}
}
