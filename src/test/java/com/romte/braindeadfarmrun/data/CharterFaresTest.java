package com.romte.braindeadfarmrun.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CharterFaresTest
{
	@Test
	public void usesExactFareAndCabinFeverDiscount()
	{
		assertEquals(2500, CharterFares.fare(1455, 2968, 0, 2760, 3238, 0, false));
		assertEquals(1250, CharterFares.fare(1455, 2968, 0, 2760, 3238, 0, true));
		assertEquals(480, CharterFares.fare(2792, 3414, 0, 2760, 3238, 0, false));
		assertEquals(240, CharterFares.fare(2792, 3414, 0, 2760, 3238, 0, true));
	}

	@Test
	public void fallsBackToBaseFareWhenNoHalfFareExists()
	{
		assertEquals(1950, CharterFares.fare(2760, 3238, 0, 3671, 2931, 0, false));
		assertEquals(1950, CharterFares.fare(2760, 3238, 0, 3671, 2931, 0, true));
	}
}
