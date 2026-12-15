package com.romte.braindeadfarmrun.bank;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BankTabTest
{
	@Test
	public void quetzalWhistleTiersAreRankedByCapacity()
	{
		int basic = BankTab.variantScoreForName("Basic quetzal whistle");
		int enhanced = BankTab.variantScoreForName("Enhanced quetzal whistle");
		int perfected = BankTab.variantScoreForName("Perfected quetzal whistle");
		int infinite = BankTab.variantScoreForName("Perfected quetzal whistle(i)");

		assertTrue(basic < enhanced);
		assertTrue(enhanced < perfected);
		assertTrue(perfected < infinite);
	}

	@Test
	public void radaBlessingTiersKeepNumericRanking()
	{
		assertTrue(BankTab.variantScoreForName("Rada's blessing 4")
			> BankTab.variantScoreForName("Rada's blessing 1"));
	}
}
