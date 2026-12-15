package com.romte.braindeadfarmrun.bank;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;

public class SupplyPlannerTest
{
	@Test
	public void recognisesAllRunePouchVarbits()
	{
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_1));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_2));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_3));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_4));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_5));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_TYPE_6));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_1));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_2));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_3));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_4));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_5));
		assertTrue(SupplyPlanner.isRunePouchVarbit(VarbitID.RUNE_POUCH_QUANTITY_6));
	}

	@Test
	public void ignoresUnrelatedVarbits()
	{
		assertFalse(SupplyPlanner.isRunePouchVarbit(VarbitID.SPELLBOOK));
		assertFalse(SupplyPlanner.isRunePouchVarbit(-1));
	}

	@Test
	public void resolvesSalveGraveyardTablet()
	{
		assertArrayEquals(new int[]{ItemID.TELETAB_SALVE},
			SupplyPlanner.explicitIds("Salve Graveyard teleport"));
	}

	@Test
	public void resolvesUntradeableTravelItems()
	{
		assertArrayEquals(
			new int[]{ItemID.SKILLCAPE_FARMING, ItemID.SKILLCAPE_FARMING_TRIMMED},
			SupplyPlanner.explicitIds("Farming cape"));
		assertArrayEquals(new int[]{ItemID.MM2_ROYAL_SEED_POD},
			SupplyPlanner.explicitIds("Royal seed pod"));
	}

	@Test
	public void resolvesAllRadaBlessingTiers()
	{
		assertArrayEquals(new int[]{
				ItemID.ZEAH_BLESSING_EASY, ItemID.ZEAH_BLESSING_MEDIUM,
				ItemID.ZEAH_BLESSING_HARD, ItemID.ZEAH_BLESSING_ELITE
			},
			SupplyPlanner.explicitIds("Rada's blessing"));
	}

	@Test
	public void resolvesActualQuetzalWhistlesInsteadOfBlueprints()
	{
		assertArrayEquals(new int[]{
				ItemID.HG_QUETZALWHISTLE_BASIC,
				ItemID.HG_QUETZALWHISTLE_ENHANCED,
				ItemID.HG_QUETZALWHISTLE_PERFECTED,
				ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE
			},
			SupplyPlanner.explicitIds("Quetzal whistle"));
	}

	@Test
	public void resolvesFairyRingStaves()
	{
		assertArrayEquals(
			new int[]{ItemID.DRAMEN_STAFF, ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF},
			SupplyPlanner.explicitIds("Dramen staff"));
	}

	@Test
	public void detectsFairyRingCodes()
	{
		assertTrue(SupplyPlanner.isFairyRingTransport("ALQ", "alq"));
		assertTrue(SupplyPlanner.isFairyRingTransport("A L Q", "a l q"));
		assertTrue(SupplyPlanner.isFairyRingTransport("Fairy ring: ALQ", "fairy ring: alq"));
		assertFalse(SupplyPlanner.isFairyRingTransport("Camelot Teleport", "camelot teleport"));
	}

	@Test
	public void onlyMapsExplicitBrimhavenTablets()
	{
		assertFalse(SupplyPlanner.isBrimhavenTabletTransport("brimhaven"));
		assertTrue(SupplyPlanner.isBrimhavenTabletTransport("brimhaven tablet"));
		assertTrue(SupplyPlanner.isBrimhavenTabletTransport("brimhaven teleport"));
	}
}
