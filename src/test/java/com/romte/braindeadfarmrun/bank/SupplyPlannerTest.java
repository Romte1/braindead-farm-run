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
}
