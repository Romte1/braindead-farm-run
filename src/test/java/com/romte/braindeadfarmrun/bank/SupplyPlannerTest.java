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
	public void resolvesAllChargedTravelVariants()
	{
		assertArrayEquals(new int[]{
				ItemID.RING_OF_DUELING_8, ItemID.RING_OF_DUELING_7, ItemID.RING_OF_DUELING_6,
				ItemID.RING_OF_DUELING_5, ItemID.RING_OF_DUELING_4, ItemID.RING_OF_DUELING_3,
				ItemID.RING_OF_DUELING_2, ItemID.RING_OF_DUELING_1
			},
			SupplyPlanner.explicitIds("Ring of dueling"));
		assertArrayEquals(new int[]{
				ItemID.RING_OF_WEALTH_5, ItemID.RING_OF_WEALTH_4, ItemID.RING_OF_WEALTH_3,
				ItemID.RING_OF_WEALTH_2, ItemID.RING_OF_WEALTH_1
			},
			SupplyPlanner.explicitIds("Ring of wealth"));
		assertArrayEquals(new int[]{
				ItemID.JEWL_NECKLACE_OF_SKILLS_6, ItemID.JEWL_NECKLACE_OF_SKILLS_5,
				ItemID.JEWL_NECKLACE_OF_SKILLS_4, ItemID.JEWL_NECKLACE_OF_SKILLS_3,
				ItemID.JEWL_NECKLACE_OF_SKILLS_2, ItemID.JEWL_NECKLACE_OF_SKILLS_1
			},
			SupplyPlanner.explicitIds("Skills necklace"));
		assertArrayEquals(new int[]{
				ItemID.NECKLACE_OF_MINIGAMES_8, ItemID.NECKLACE_OF_MINIGAMES_7,
				ItemID.NECKLACE_OF_MINIGAMES_6, ItemID.NECKLACE_OF_MINIGAMES_5,
				ItemID.NECKLACE_OF_MINIGAMES_4, ItemID.NECKLACE_OF_MINIGAMES_3,
				ItemID.NECKLACE_OF_MINIGAMES_2, ItemID.NECKLACE_OF_MINIGAMES_1
			},
			SupplyPlanner.explicitIds("Games necklace"));
		assertArrayEquals(new int[]{
				ItemID.JEWL_BRACELET_OF_COMBAT_6, ItemID.JEWL_BRACELET_OF_COMBAT_5,
				ItemID.JEWL_BRACELET_OF_COMBAT_4, ItemID.JEWL_BRACELET_OF_COMBAT_3,
				ItemID.JEWL_BRACELET_OF_COMBAT_2, ItemID.JEWL_BRACELET_OF_COMBAT_1
			},
			SupplyPlanner.explicitIds("Combat bracelet"));
		assertArrayEquals(new int[]{
				ItemID.AMULET_OF_GLORY_6, ItemID.AMULET_OF_GLORY_5,
				ItemID.AMULET_OF_GLORY_4, ItemID.AMULET_OF_GLORY_3,
				ItemID.AMULET_OF_GLORY_2, ItemID.AMULET_OF_GLORY_1
			},
			SupplyPlanner.explicitIds("Amulet of glory"));
		assertArrayEquals(new int[]{
				ItemID.BURNING_AMULET_5, ItemID.BURNING_AMULET_4, ItemID.BURNING_AMULET_3,
				ItemID.BURNING_AMULET_2, ItemID.BURNING_AMULET_1
			},
			SupplyPlanner.explicitIds("Burning amulet"));
		assertArrayEquals(new int[]{
				ItemID.NECKLACE_OF_PASSAGE_5, ItemID.NECKLACE_OF_PASSAGE_4,
				ItemID.NECKLACE_OF_PASSAGE_3, ItemID.NECKLACE_OF_PASSAGE_2,
				ItemID.NECKLACE_OF_PASSAGE_1
			},
			SupplyPlanner.explicitIds("Necklace of passage"));
		assertArrayEquals(new int[]{
				ItemID.SLAYER_RING_8, ItemID.SLAYER_RING_7, ItemID.SLAYER_RING_6,
				ItemID.SLAYER_RING_5, ItemID.SLAYER_RING_4, ItemID.SLAYER_RING_3,
				ItemID.SLAYER_RING_2, ItemID.SLAYER_RING_1, ItemID.SLAYER_RING_ETERNAL
			},
			SupplyPlanner.explicitIds("Slayer ring"));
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
