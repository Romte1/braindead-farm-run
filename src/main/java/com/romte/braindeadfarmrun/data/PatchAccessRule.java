package com.romte.braindeadfarmrun.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntPredicate;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;

/**
 * The requirements needed to reach a patch. The rule is pure so it can be tested without a
 * client; {@code PatchAccess} supplies the live quest, level and diary values.
 */
public final class PatchAccessRule
{
	public static final PatchAccessRule NONE = new PatchAccessRule(0,
		Collections.emptyList(), 0);

	private final int farmingLevel;
	private final List<QuestRequirement> quests;
	private final int diaryVarbit;

	public PatchAccessRule(int farmingLevel, List<QuestRequirement> quests, int diaryVarbit)
	{
		this.farmingLevel = Math.max(0, farmingLevel);
		this.quests = Collections.unmodifiableList(new ArrayList<>(quests));
		this.diaryVarbit = diaryVarbit;
	}

	public static QuestRequirement quest(Quest quest, QuestState minimumState)
	{
		return new QuestRequirement(quest, minimumState);
	}

	public boolean isMet(int farming, Function<Quest, QuestState> questStates,
		IntPredicate diaryComplete)
	{
		if (farming < farmingLevel)
		{
			return false;
		}
		for (QuestRequirement requirement : quests)
		{
			QuestState state = questStates.apply(requirement.quest);
			if (!meets(state, requirement.minimumState))
			{
				return false;
			}
		}
		return diaryVarbit == 0 || diaryComplete.test(diaryVarbit);
	}

	private static boolean meets(QuestState actual, QuestState minimum)
	{
		if (actual == null || minimum == null || minimum == QuestState.NOT_STARTED)
		{
			return true;
		}
		if (minimum == QuestState.FINISHED)
		{
			return actual == QuestState.FINISHED;
		}
		return actual == QuestState.IN_PROGRESS || actual == QuestState.FINISHED;
	}

	public int getFarmingLevel()
	{
		return farmingLevel;
	}

	public List<QuestRequirement> getQuests()
	{
		return quests;
	}

	public int getDiaryVarbit()
	{
		return diaryVarbit;
	}

	public static final class QuestRequirement
	{
		private final Quest quest;
		private final QuestState minimumState;

		private QuestRequirement(Quest quest, QuestState minimumState)
		{
			this.quest = Objects.requireNonNull(quest, "quest");
			this.minimumState = Objects.requireNonNull(minimumState, "minimumState");
		}

		public Quest getQuest()
		{
			return quest;
		}

		public QuestState getMinimumState()
		{
			return minimumState;
		}
	}
}
