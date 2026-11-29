package com.romte.braindeadfarmrun.runtime;

import com.romte.braindeadfarmrun.data.PatchAccessRule;
import com.romte.braindeadfarmrun.data.PatchAccessRules;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Skill;

/** Checks the account's quest, diary and Farming-level access before adding a patch to a run. */
@Singleton
public class PatchAccess
{
	private final Client client;

	@Inject
	PatchAccess(Client client)
	{
		this.client = client;
	}

	/** Must be called on the client thread. */
	public boolean isAvailable(PatchDefinition patch)
	{
		PatchAccessRule rule = PatchAccessRules.forPatch(patch.getId());
		return rule.isMet(
			client.getRealSkillLevel(Skill.FARMING),
			quest -> quest.getState(client),
			varbit -> client.getVarbitValue(varbit) == 1);
	}
}
