package com.romte.braindeadfarmrun.data;

import static com.romte.braindeadfarmrun.data.PatchAccessRule.quest;
import static net.runelite.api.Quest.BONE_VOYAGE;
import static net.runelite.api.Quest.CHILDREN_OF_THE_SUN;
import static net.runelite.api.Quest.MAKING_FRIENDS_WITH_MY_ARM;
import static net.runelite.api.Quest.MOURNINGS_END_PART_I;
import static net.runelite.api.Quest.MY_ARMS_BIG_ADVENTURE;
import static net.runelite.api.Quest.PRIEST_IN_PERIL;
import static net.runelite.api.Quest.THE_GREAT_BRAIN_ROBBERY;
import static net.runelite.api.Quest.THE_RIBBITING_TALE_OF_A_LILY_PAD_LABOUR_DISPUTE;
import static net.runelite.api.Quest.TROUBLED_TORTUGANS;
import static net.runelite.api.QuestState.FINISHED;
import static net.runelite.api.QuestState.IN_PROGRESS;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.VarbitID;

/**
 * Access requirements for every restricted patch supported by the plugin. A patch without an
 * entry is accessible without quests, diaries or a Farming level gate.
 */
public final class PatchAccessRules
{
	private static final Map<String, PatchAccessRule> RULES;

	static
	{
		Map<String, PatchAccessRule> rules = new LinkedHashMap<>();
		rule(rules, "nemus_retreat_tree", 0, List.of(quest(CHILDREN_OF_THE_SUN, FINISHED)), 0);
		rule(rules, "farming_guild_tree", 65, List.of(), 0);

		rule(rules, "farming_guild_fruit", 85, List.of(), 0);
		rule(rules, "kastori_fruit", 0, List.of(quest(CHILDREN_OF_THE_SUN, FINISHED)), 0);
		rule(rules, "lletya_fruit", 0, List.of(quest(MOURNINGS_END_PART_I, IN_PROGRESS)), 0);

		rule(rules, "summer_shore_calquat", 0,
			List.of(quest(CHILDREN_OF_THE_SUN, FINISHED),
				quest(TROUBLED_TORTUGANS, IN_PROGRESS)), 0);
		rule(rules, "kastori_calquat", 0, List.of(quest(CHILDREN_OF_THE_SUN, FINISHED)), 0);

		for (String id : new String[]{
			"fossil_hardwood_east", "fossil_hardwood_middle", "fossil_hardwood_west"
		})
		{
			rule(rules, id, 0, List.of(quest(BONE_VOYAGE, FINISHED)), 0);
		}
		rule(rules, "locus_oasis_hardwood", 0,
			List.of(quest(CHILDREN_OF_THE_SUN, FINISHED),
				quest(THE_RIBBITING_TALE_OF_A_LILY_PAD_LABOUR_DISPUTE, FINISHED)), 0);

		for (String id : new String[]{"fossil_seaweed_north", "fossil_seaweed_south"})
		{
			rule(rules, id, 0, List.of(quest(BONE_VOYAGE, FINISHED)), 0);
		}

		for (String id : new String[]{"morytania_herb", "morytania_allotment_a",
			"morytania_allotment_b"})
		{
			rule(rules, id, 0, List.of(quest(PRIEST_IN_PERIL, FINISHED)), 0);
		}
		rule(rules, "farming_guild_herb", 65, List.of(), 0);
		rule(rules, "varlamore_herb", 0, List.of(quest(CHILDREN_OF_THE_SUN, FINISHED)), 0);
		rule(rules, "troll_herb", 0, List.of(quest(MY_ARMS_BIG_ADVENTURE, FINISHED)), 0);
		rule(rules, "weiss_herb", 0, List.of(quest(MAKING_FRIENDS_WITH_MY_ARM, FINISHED)), 0);
		rule(rules, "harmony_herb", 0, List.of(quest(THE_GREAT_BRAIN_ROBBERY, IN_PROGRESS)),
			VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE);

		for (String id : new String[]{"varlamore_allotment_a", "varlamore_allotment_b"})
		{
			rule(rules, id, 0, List.of(quest(CHILDREN_OF_THE_SUN, FINISHED)), 0);
		}
		rule(rules, "harmony_allotment", 0,
			List.of(quest(THE_GREAT_BRAIN_ROBBERY, IN_PROGRESS)), 0);
		for (String id : new String[]{"guild_allotment_a", "guild_allotment_b"})
		{
			rule(rules, id, 45, List.of(), 0);
		}

		RULES = Collections.unmodifiableMap(rules);
	}

	private PatchAccessRules()
	{
	}

	private static void rule(Map<String, PatchAccessRule> rules, String patchId, int farmingLevel,
		List<PatchAccessRule.QuestRequirement> quests, int diaryVarbit)
	{
		PatchAccessRule previous = rules.put(patchId,
			new PatchAccessRule(farmingLevel, quests, diaryVarbit));
		if (previous != null)
		{
			throw new IllegalStateException("Duplicate patch access rule: " + patchId);
		}
	}

	public static PatchAccessRule forPatch(String patchId)
	{
		return RULES.getOrDefault(patchId, PatchAccessRule.NONE);
	}

	public static Map<String, PatchAccessRule> restrictedPatches()
	{
		return RULES;
	}

	/** Used by tests to prove that no unexpected patch is silently gated. */
	public static boolean isRestricted(String patchId)
	{
		return RULES.containsKey(patchId);
	}
}
