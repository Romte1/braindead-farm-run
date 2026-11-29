package com.romte.braindeadfarmrun.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import java.util.List;
import java.util.Set;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;

public class PatchAccessRulesTest
{
	private static final Set<String> EXPECTED_RESTRICTED = Set.of(
		"nemus_retreat_tree",
		"farming_guild_tree",
		"farming_guild_fruit",
		"kastori_fruit",
		"lletya_fruit",
		"summer_shore_calquat",
		"kastori_calquat",
		"fossil_hardwood_east",
		"fossil_hardwood_middle",
		"fossil_hardwood_west",
		"locus_oasis_hardwood",
		"fossil_seaweed_north",
		"fossil_seaweed_south",
		"morytania_herb",
		"farming_guild_herb",
		"varlamore_herb",
		"troll_herb",
		"weiss_herb",
		"harmony_herb",
		"morytania_allotment_a",
		"morytania_allotment_b",
		"varlamore_allotment_a",
		"varlamore_allotment_b",
		"harmony_allotment",
		"guild_allotment_a",
		"guild_allotment_b");

	@Test
	public void everyRestrictedPatchIsKnownAndExpected()
	{
		assertEquals(EXPECTED_RESTRICTED, PatchAccessRules.restrictedPatches().keySet());
		for (String id : EXPECTED_RESTRICTED)
		{
			assertNotNull(id, Patches.byId(id));
		}
	}

	@Test
	public void everyRestrictedPatchBlocksAnUnfinishedAccount()
	{
		for (String id : EXPECTED_RESTRICTED)
		{
			PatchAccessRule rule = PatchAccessRules.forPatch(id);
			assertFalse(id, rule.isMet(1, quest -> QuestState.NOT_STARTED, varbit -> false));
		}
	}

	@Test
	public void unrestrictedPatchesRemainAvailable()
	{
		for (PatchDefinition patch : Patches.all())
		{
			if (EXPECTED_RESTRICTED.contains(patch.getId()))
			{
				continue;
			}
			assertFalse(patch.getId(), PatchAccessRules.isRestricted(patch.getId()));
			assertTrue(patch.getId(), PatchAccessRules.forPatch(patch.getId())
				.isMet(1, quest -> QuestState.NOT_STARTED, varbit -> false));
		}
	}

	@Test
	public void weissNeedsMakingFriendsWithMyArm()
	{
		PatchAccessRule rule = rule("weiss_herb");
		assertFalse(rule.isMet(99, quest -> QuestState.IN_PROGRESS, varbit -> true));
		assertTrue(rule.isMet(99, quest -> QuestState.FINISHED, varbit -> true));
		assertQuest(rule, Quest.MAKING_FRIENDS_WITH_MY_ARM, QuestState.FINISHED);
	}

	@Test
	public void harmonyHerbNeedsGreatBrainRobberyAndEliteDiary()
	{
		PatchAccessRule rule = rule("harmony_herb");
		assertFalse(rule.isMet(99, quest -> QuestState.IN_PROGRESS, varbit -> false));
		assertFalse(rule.isMet(99, quest -> QuestState.NOT_STARTED, varbit -> true));
		assertTrue(rule.isMet(99, quest -> QuestState.IN_PROGRESS, varbit -> true));
		assertQuest(rule, Quest.THE_GREAT_BRAIN_ROBBERY, QuestState.IN_PROGRESS);
		assertEquals(VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE, rule.getDiaryVarbit());

		PatchAccessRule allotment = rule("harmony_allotment");
		assertTrue(allotment.isMet(99, quest -> QuestState.IN_PROGRESS, varbit -> false));
		assertEquals(0, allotment.getDiaryVarbit());
	}

	@Test
	public void farmingGuildUsesTheCorrectTierLevels()
	{
		assertLevel("guild_allotment_a", 45);
		assertLevel("guild_allotment_b", 45);
		assertLevel("farming_guild_herb", 65);
		assertLevel("farming_guild_tree", 65);
		assertLevel("farming_guild_fruit", 85);
	}

	@Test
	public void varlamoreAndFossilIslandAreQuestGated()
	{
		for (String id : List.of("nemus_retreat_tree", "kastori_fruit", "kastori_calquat",
			"varlamore_herb", "varlamore_allotment_a", "varlamore_allotment_b"))
		{
			assertQuest(rule(id), Quest.CHILDREN_OF_THE_SUN, QuestState.FINISHED);
		}
		for (String id : List.of("fossil_hardwood_east", "fossil_hardwood_middle",
			"fossil_hardwood_west", "fossil_seaweed_north", "fossil_seaweed_south"))
		{
			assertQuest(rule(id), Quest.BONE_VOYAGE, QuestState.FINISHED);
		}
	}

	@Test
	public void morytaniaTrollAndLletyaUseTheirUnlockQuests()
	{
		assertQuest(rule("morytania_herb"), Quest.PRIEST_IN_PERIL, QuestState.FINISHED);
		assertQuest(rule("morytania_allotment_a"), Quest.PRIEST_IN_PERIL, QuestState.FINISHED);
		assertQuest(rule("morytania_allotment_b"), Quest.PRIEST_IN_PERIL, QuestState.FINISHED);
		assertQuest(rule("troll_herb"), Quest.MY_ARMS_BIG_ADVENTURE, QuestState.FINISHED);
		assertQuest(rule("lletya_fruit"), Quest.MOURNINGS_END_PART_I, QuestState.IN_PROGRESS);
	}

	@Test
	public void multiQuestPatchesRequireBothQuests()
	{
		PatchAccessRule summer = rule("summer_shore_calquat");
		assertFalse(summer.isMet(99,
			quest -> quest == Quest.CHILDREN_OF_THE_SUN
				? QuestState.FINISHED : QuestState.NOT_STARTED, varbit -> true));
		assertTrue(summer.isMet(99, quest -> QuestState.FINISHED, varbit -> true));

		PatchAccessRule locus = rule("locus_oasis_hardwood");
		assertFalse(locus.isMet(99,
			quest -> quest == Quest.CHILDREN_OF_THE_SUN
				? QuestState.FINISHED : QuestState.NOT_STARTED, varbit -> true));
		assertTrue(locus.isMet(99, quest -> QuestState.FINISHED, varbit -> true));
	}

	private static PatchAccessRule rule(String id)
	{
		return PatchAccessRules.forPatch(id);
	}

	private static void assertLevel(String id, int level)
	{
		PatchAccessRule rule = rule(id);
		assertEquals(id, level, rule.getFarmingLevel());
		assertFalse(id, rule.isMet(level - 1, quest -> QuestState.FINISHED, varbit -> true));
		assertTrue(id, rule.isMet(level, quest -> QuestState.FINISHED, varbit -> true));
	}

	private static void assertQuest(PatchAccessRule rule, Quest quest, QuestState state)
	{
		boolean found = false;
		for (PatchAccessRule.QuestRequirement requirement : rule.getQuests())
		{
			if (requirement.getQuest() == quest)
			{
				assertEquals(state, requirement.getMinimumState());
				found = true;
			}
		}
		assertTrue("Missing quest requirement " + quest, found);
	}
}
