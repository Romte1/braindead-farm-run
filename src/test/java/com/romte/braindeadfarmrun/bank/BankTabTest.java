package com.romte.braindeadfarmrun.bank;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.runelite.api.gameval.ItemID;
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

	@Test
	public void chargedJewelleryFallsBackToOwnedVariant()
	{
		int[] ringIds = {ItemID.RING_OF_DUELING_8, ItemID.RING_OF_DUELING_7};
		int selected = BankTab.selectDisplayVariant(ringIds, id -> variantName(id), id -> 0,
			id -> id == ItemID.RING_OF_DUELING_7 ? 1 : 0);
		assertEquals(ItemID.RING_OF_DUELING_7, selected);
	}

	@Test
	public void tieredItemsUseOwnedVariantWhenBankIsEmpty()
	{
		int[] whistleIds = {
			ItemID.HG_QUETZALWHISTLE_BASIC, ItemID.HG_QUETZALWHISTLE_PERFECTED
		};
		assertEquals(ItemID.HG_QUETZALWHISTLE_BASIC, BankTab.selectDisplayVariant(whistleIds,
			BankTabTest::variantName, id -> 0,
			id -> id == ItemID.HG_QUETZALWHISTLE_BASIC ? 1 : 0));
		int[] blessingIds = {ItemID.ZEAH_BLESSING_ELITE, ItemID.ZEAH_BLESSING_MEDIUM};
		assertEquals(ItemID.ZEAH_BLESSING_MEDIUM, BankTab.selectDisplayVariant(blessingIds,
			BankTabTest::variantName, id -> 0,
			id -> id == ItemID.ZEAH_BLESSING_MEDIUM ? 1 : 0));
		int[] staminaIds = {ItemID._4DOSESTAMINA, ItemID._2DOSESTAMINA};
		assertEquals(ItemID._2DOSESTAMINA, BankTab.selectDisplayVariant(staminaIds,
			BankTabTest::variantName, id -> 0,
			id -> id == ItemID._2DOSESTAMINA ? 1 : 0));
	}

	private static String variantName(int id)
	{
		if (id == ItemID.RING_OF_DUELING_8 || id == ItemID.RING_OF_DUELING_7)
		{
			return id == ItemID.RING_OF_DUELING_8 ? "Ring of dueling(8)" : "Ring of dueling(7)";
		}
		if (id == ItemID.HG_QUETZALWHISTLE_BASIC)
		{
			return "Basic quetzal whistle";
		}
		if (id == ItemID.HG_QUETZALWHISTLE_PERFECTED)
		{
			return "Perfected quetzal whistle";
		}
		if (id == ItemID.ZEAH_BLESSING_ELITE)
		{
			return "Rada's blessing 4";
		}
		if (id == ItemID.ZEAH_BLESSING_MEDIUM)
		{
			return "Rada's blessing 2";
		}
		if (id == ItemID._4DOSESTAMINA)
		{
			return "Stamina potion(4)";
		}
		if (id == ItemID._2DOSESTAMINA)
		{
			return "Stamina potion(2)";
		}
		return "Unknown";
	}
}
