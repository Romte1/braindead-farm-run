package com.romte.braindeadfarmrun.data;

import static org.junit.Assert.assertNotNull;

import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import org.junit.Test;

public class BankLocationsTest
{
	@Test
	public void everyPatchBankHintHasCoordinates()
	{
		for (PatchDefinition patch : Patches.all())
		{
			if (patch.getBank() == null)
			{
				continue;
			}
			assertNotNull(patch.getId() + " bank: " + patch.getBank(),
				BankLocations.byName(patch.getBank()));
		}
	}
}
