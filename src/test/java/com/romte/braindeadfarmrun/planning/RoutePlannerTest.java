package com.romte.braindeadfarmrun.planning;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.romte.braindeadfarmrun.data.Patches;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import com.romte.braindeadfarmrun.domain.patch.PatchType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class RoutePlannerTest
{
	@Test
	public void nearestNeighbourFromStart()
	{
		PatchDefinition far = patch("far", 10, 0);
		PatchDefinition near = patch("near", 1, 0);
		PatchDefinition middle = patch("middle", 2, 0);

		List<PatchDefinition> route = RoutePlanner.plan(Arrays.asList(far, near, middle), 0, 0);

		assertEquals(3, route.size());
		assertEquals("near", route.get(0).getId());
		assertEquals("middle", route.get(1).getId());
		assertEquals("far", route.get(2).getId());
	}

	@Test
	public void nearestNeighbourUsesBothAxes()
	{
		PatchDefinition diagonal = patch("diagonal", 5, 5);
		PatchDefinition close = patch("close", 1, 1);
		PatchDefinition next = patch("next", 2, 2);

		List<PatchDefinition> route = RoutePlanner.plan(Arrays.asList(diagonal, close, next), 0, 0);

		assertEquals("close", route.get(0).getId());
		assertEquals("next", route.get(1).getId());
		assertEquals("diagonal", route.get(2).getId());
	}

	@Test
	public void emptyAndSinglePatch()
	{
		assertTrue(RoutePlanner.plan(Collections.emptyList(), 0, 0).isEmpty());

		PatchDefinition only = patch("only", 3, 4);
		List<PatchDefinition> route = RoutePlanner.plan(Collections.singletonList(only), 0, 0);
		assertEquals(1, route.size());
		assertEquals("only", route.get(0).getId());
	}

	@Test
	public void noHarvestFirstPutsTreesAndHardwoodBeforeFruit()
	{
		PatchDefinition fruit = patch("fruit", 1, 1, PatchType.FRUIT_TREE);
		PatchDefinition tree = patch("tree", 10, 10, PatchType.TREE);
		PatchDefinition hardwood = patch("hardwood", 20, 20, PatchType.HARDWOOD_TREE);

		List<PatchDefinition> route = RoutePlanner.plan(
			Arrays.asList(fruit, tree, hardwood), 0, 0, true);

		assertEquals("tree", route.get(0).getId());
		assertEquals("hardwood", route.get(1).getId());
		assertEquals("fruit", route.get(2).getId());
	}

	@Test
	public void seaweedIsAlwaysLast()
	{
		PatchDefinition herb = patch("herb", 20, 20);
		PatchDefinition seaweed = patch("seaweed", 1, 1, PatchType.SEAWEED);

		List<PatchDefinition> route = RoutePlanner.plan(Arrays.asList(herb, seaweed), 0, 0);

		assertEquals("herb", route.get(0).getId());
		assertEquals("seaweed", route.get(1).getId());
	}

	@Test
	public void relocatesBlockToAvoidBacktracking()
	{
		PatchDefinition first = patch("first", 1000, 0);
		PatchDefinition second = patch("second", 1100, 0);
		PatchDefinition third = patch("third", 1200, 0);
		PatchDefinition behind = patch("behind", -1000, 0);

		List<PatchDefinition> route = RoutePlanner.plan(
			Arrays.asList(first, second, third, behind), 0, 0);

		assertEquals("behind", route.get(0).getId());
		assertEquals("first", route.get(1).getId());
		assertEquals("second", route.get(2).getId());
		assertEquals("third", route.get(3).getId());
	}

	@Test
	public void sameSitePatchesStayTogether()
	{
		List<PatchDefinition> patches = new ArrayList<>();
		patches.addAll(Patches.forType(PatchType.HERB));
		patches.addAll(Patches.forType(PatchType.ALLOTMENT));

		List<PatchDefinition> route = RoutePlanner.plan(patches, 3222, 3418);
		int herb = route.indexOf(Patches.byId("falador_herb"));
		int north = route.indexOf(Patches.byId("falador_allotment_a"));
		int south = route.indexOf(Patches.byId("falador_allotment_b"));
		int min = Math.min(herb, Math.min(north, south));
		int max = Math.max(herb, Math.max(north, south));

		assertEquals(3, max - min + 1);
	}

	@Test
	public void farmingGuildComesAfterOtherPatchesButBeforeSeaweed()
	{
		PatchDefinition herb = patch("herb", 1, 1);
		PatchDefinition guild = patch("guild", 2, 2, PatchType.ALLOTMENT, "Farming Guild bank");
		PatchDefinition seaweed = patch("seaweed", 3, 3, PatchType.SEAWEED);

		List<PatchDefinition> route = RoutePlanner.plan(Arrays.asList(seaweed, guild, herb), 0, 0);

		assertEquals("herb", route.get(0).getId());
		assertEquals("guild", route.get(1).getId());
		assertEquals("seaweed", route.get(2).getId());
	}

	private static PatchDefinition patch(String id, int x, int y)
	{
		return patch(id, x, y, PatchType.HERB);
	}

	private static PatchDefinition patch(String id, int x, int y, PatchType type)
	{
		return patch(id, x, y, type, null);
	}

	private static PatchDefinition patch(String id, int x, int y, PatchType type, String bank)
	{
		return new PatchDefinition(id, id, type, x, y, 0, new int[]{1}, 1, null, bank);
	}
}
