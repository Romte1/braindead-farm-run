package com.romte.braindeadfarmrun.runtime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.romte.braindeadfarmrun.domain.patch.Crop;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import com.romte.braindeadfarmrun.domain.patch.PatchState;
import com.romte.braindeadfarmrun.domain.patch.PatchType;
import java.time.Instant;
import java.util.List;
import org.junit.Test;

public class StopGuideTest
{
	@Test
	public void treePaymentSkipsCompost()
	{
		StopGuide guide = guide(true);
		List<String> steps = guide.stepLines();

		assertTrue(hasStep(steps, "Pay the farmer to protect it"));
		assertFalse(hasStep(steps, "Use Compost"));
	}

	@Test
	public void fruitTreeTargetsTreeUntilCheckHealth()
	{
		PatchDefinition patch = new PatchDefinition("test_fruit", "Test fruit tree",
			PatchType.FRUIT_TREE, 1, 1, 0, new int[]{1}, 1, null, null);
		PatchState state = PatchState.planted("test_fruit", Crop.DRAGONFRUIT,
			Instant.now().minusSeconds(3600), true).withCheckHealth(true);
		StopGuide guide = new StopGuide(patch, state, Crop.DRAGONFRUIT, "Compost",
			false, false, true);

		assertFalse(guide.isFarmerTarget());
		assertTrue(hasStep(guide.stepLines(), "Check-health"));
	}

	@Test
	public void treeCompostSkipsPayment()
	{
		StopGuide guide = guide(false);
		List<String> steps = guide.stepLines();

		assertTrue(hasStep(steps, "Use Compost"));
		assertFalse(hasStep(steps, "Pay the farmer to protect it"));
	}

	private static StopGuide guide(boolean payProtection)
	{
		PatchDefinition patch = new PatchDefinition("test_tree", "Test tree", PatchType.TREE,
			1, 1, 0, new int[]{1}, 1, null, null);
		return new StopGuide(patch, null, Crop.MAGIC, "Compost", false, false,
			payProtection);
	}

	private static boolean hasStep(List<String> steps, String prefix)
	{
		for (String step : steps)
		{
			if (step.contains(prefix))
			{
				return true;
			}
		}
		return false;
	}
}
