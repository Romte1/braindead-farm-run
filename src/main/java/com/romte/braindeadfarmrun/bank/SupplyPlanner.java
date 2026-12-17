package com.romte.braindeadfarmrun.bank;

import com.romte.braindeadfarmrun.BraindeadFarmRunConfig;
import com.romte.braindeadfarmrun.domain.patch.Crop;
import com.romte.braindeadfarmrun.domain.patch.FreeProtection;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import com.romte.braindeadfarmrun.domain.patch.PatchState;
import com.romte.braindeadfarmrun.domain.patch.PatchType;
import com.romte.braindeadfarmrun.data.TravelItems;
import com.romte.braindeadfarmrun.planning.SeedSelector;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.game.ItemManager;
import net.runelite.http.api.item.ItemPrice;

/**
 * Builds the list of items needed for the selected run types: tools, seeds/saplings, payments
 * and the best compost choice. Counts are compared against the bank, inventory and worn
 * equipment.
 */
@Slf4j
@Singleton
public class SupplyPlanner
{
	private static final int[] RUNE_POUCH_TYPE_VARBITS = {
		VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3,
		VarbitID.RUNE_POUCH_TYPE_4, VarbitID.RUNE_POUCH_TYPE_5, VarbitID.RUNE_POUCH_TYPE_6
	};
	private static final int[] RUNE_POUCH_QTY_VARBITS = {
		VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2,
		VarbitID.RUNE_POUCH_QUANTITY_3, VarbitID.RUNE_POUCH_QUANTITY_4,
		VarbitID.RUNE_POUCH_QUANTITY_5, VarbitID.RUNE_POUCH_QUANTITY_6
	};
	private static final int[] RUNE_POUCH_IDS = {
		ItemID.DIVINE_RUNE_POUCH, ItemID.BH_RUNE_POUCH,
		ItemID.DIVINE_RUNE_POUCH_TROUVER, ItemID.BH_RUNE_POUCH_TROUVER
	};
	private static final String[][] COMBINATION_RUNES = {
		{"Mist rune", "Air rune", "Water rune"},
		{"Dust rune", "Air rune", "Earth rune"},
		{"Mud rune", "Water rune", "Earth rune"},
		{"Smoke rune", "Air rune", "Fire rune"},
		{"Steam rune", "Water rune", "Fire rune"},
		{"Lava rune", "Earth rune", "Fire rune"},
		{"Sunfire rune", "Fire rune"},
		{"Aether rune", "Soul rune"}
	};

	private final Client client;
	private final ItemManager itemManager;
	private final BraindeadFarmRunConfig config;
	private final SeedSelector seedSelector;
	private final Map<String, int[]> resolveCache = new ConcurrentHashMap<>();
	private final Map<String, int[]> chargedCache = new ConcurrentHashMap<>();
	private int lastPouchItemId;
	private volatile boolean magicSecateurs;
	private volatile boolean fairyRingStaffRequired = true;
	private volatile FreeProtection freeProtection = FreeProtection.NONE;

	@Inject
	SupplyPlanner(Client client, ItemManager itemManager, BraindeadFarmRunConfig config,
		SeedSelector seedSelector)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.config = config;
		this.seedSelector = seedSelector;
	}

	/** Must be called on the client thread outside a script (Quest.getState runs a script). */
	public void refreshQuestState()
	{
		magicSecateurs = Quest.FAIRYTALE_I__GROWING_PAINS.getState(client) == QuestState.FINISHED;
		fairyRingStaffRequired =
			client.getVarbitValue(VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE) != 1;
		freeProtection = new FreeProtection(
			client.getVarbitValue(VarbitID.KOUREND_DIARY_EASY_COMPLETE) == 1,
			client.getVarbitValue(VarbitID.FALADOR_DIARY_ELITE_COMPLETE) == 1,
			Quest.A_NEW_LEAF.getState(client) == QuestState.FINISHED);
	}

	public boolean hasFreeProtection(PatchDefinition patch)
	{
		return freeProtection.appliesTo(patch);
	}

	/** True for the varbits that hold the active rune pouch contents. */
	public static boolean isRunePouchVarbit(int varbit)
	{
		for (int id : RUNE_POUCH_TYPE_VARBITS)
		{
			if (id == varbit)
			{
				return true;
			}
		}
		for (int id : RUNE_POUCH_QTY_VARBITS)
		{
			if (id == varbit)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Signature of the active pouch contents. The bank tab uses it to notice a pouch update
	 * even if the varbit event was missed while the bank was rebuilding.
	 */
	public long runePouchSignature()
	{
		if (client.getEnum(EnumID.RUNEPOUCH_RUNE) == null)
		{
			return Long.MIN_VALUE;
		}
		long signature = 0;
		for (int i = 0; i < RUNE_POUCH_TYPE_VARBITS.length; i++)
		{
			signature = signature * 31 + client.getVarbitValue(RUNE_POUCH_TYPE_VARBITS[i]);
			signature = signature * 31 + client.getVarbitValue(RUNE_POUCH_QTY_VARBITS[i]);
		}
		return signature;
	}

	public List<BankSupplyLine> plan(Set<PatchType> types, Map<String, PatchState> states,
		List<PatchDefinition> route, List<String> transports, List<Integer> requiredItems,
		int charterCoins, int totalTiles)
	{
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		Map<String, MutableLine> lines = new LinkedHashMap<>();
		Map<String, Integer> runeNeeds = new LinkedHashMap<>();

		boolean herbs = types.contains(PatchType.HERB);
		boolean allotments = types.contains(PatchType.ALLOTMENT);
		boolean trees = types.contains(PatchType.TREE);
		boolean fruitTrees = types.contains(PatchType.FRUIT_TREE);
		boolean calquats = types.contains(PatchType.CALQUAT);
		boolean hardwood = types.contains(PatchType.HARDWOOD_TREE);
		boolean seaweed = types.contains(PatchType.SEAWEED);

		int autoweed = client.getVarbitValue(VarbitID.FARMING_BLOCKWEEDS);
		boolean weeds = hasWeeds(route, states);
		if (autoweed != 2 || weeds)
		{
			add(lines, SupplyGroup.TOOLS, "Rake", 1, new int[]{ItemID.RAKE}, false);
		}
		if (herbs || allotments)
		{
			add(lines, SupplyGroup.TOOLS, "Seed dibber", 1, new int[]{ItemID.DIBBER}, false);
		}
		if (herbs || allotments || trees || fruitTrees || calquats || hardwood || seaweed)
		{
			add(lines, SupplyGroup.TOOLS, "Spade", 1, new int[]{ItemID.SPADE}, false);
		}
		if (magicSecateurs && (herbs || trees || fruitTrees || calquats || hardwood))
		{
			add(lines, SupplyGroup.TOOLS, "Magic secateurs", 1,
				new int[]{ItemID.FAIRY_ENCHANTED_SECATEURS}, false);
		}
		else if (trees || fruitTrees || calquats || hardwood)
		{
			add(lines, SupplyGroup.TOOLS, "Secateurs", 1,
				new int[]{ItemID.SECATEURS}, false);
		}
		if (seaweed)
		{
			addDivingGear(lines);
		}
		Instant now = Instant.now();
		addCompost(lines, bank, inventory, worn, plantablePatches(route, states, now));
		for (PatchDefinition patch : route)
		{
			PatchState state = states.get(patch.getId());
			PatchState.Status status = state == null ? PatchState.Status.EMPTY
				: state.statusAt(now);
			if (status == PatchState.Status.GROWING)
			{
				continue;
			}
			Crop crop = seedSelector.cropFor(patch.getType());
			if (crop != null)
			{
				add(lines, SupplyGroup.SEEDS, crop.getPlantedItemName(),
					crop.getSeedsPerPatch(), resolve(crop.getPlantedItemName()), false);
				if (crop.needsPayment() && patch.hasProtectionFarmer()
					&& payProtectionFor(patch) && !hasFreeProtection(patch))
				{
					add(lines, SupplyGroup.PAYMENTS, crop.getPaymentItem(),
						crop.getPaymentQuantity(), resolve(crop.getPaymentItem()), true);
				}
			}
			if ((patch.getType() == PatchType.TREE || patch.getType() == PatchType.FRUIT_TREE
				|| patch.getType() == PatchType.HARDWOOD_TREE)
				&& status == PatchState.Status.READY)
			{
				// Gardeners charge 200 coins to instantly remove a grown tree, fruit tree or
				// hardwood tree; chopping it yourself is optional.
				addCoins(lines, 200);
			}
		}

		for (String transport : transports)
		{
			addTransport(transport, lines, runeNeeds);
		}
		for (int itemId : requiredItems)
		{
			addRequiredItem(lines, runeNeeds, itemId);
		}
		if (charterCoins > 0)
		{
			addCoins(lines, charterCoins);
		}
		addStaminaRecommendation(lines, bank, inventory, worn, totalTiles);
		planRunes(lines, runeNeeds, bank, inventory, worn);
		for (MutableLine line : lines.values())
		{
			if (line.uses > 0)
			{
				line.need = travelNeed(line, bank, inventory, worn);
			}
		}

		List<BankSupplyLine> result = new ArrayList<>();
		Set<String> wornSlots = new HashSet<>();
		for (MutableLine line : lines.values())
		{
			int inBank = count(bank, line.itemIds);
			int carried = count(inventory, line.itemIds) + count(worn, line.itemIds);
			int have = inBank + carried;
			String where = carried >= line.need ? "carried"
				: have >= line.need ? "in your bank" : null;
			boolean wear = line.equipmentSlot != null && wornSlots.add(line.equipmentSlot);
			result.add(new BankSupplyLine(line.group, line.name, line.need, have, carried,
				line.itemIds, where, line.equipmentSlot, wear, line.noted, line.details));
		}
		return result;
	}

	/** Teleport tabs and runes are not part of the pre-route supply plan. */
	private static final int TELEPORT_SLOT_RESERVE = 6;
	private static final int INVENTORY_SLOTS = 28;

	/**
	 * Estimates whether the starting loadout needs a bank stop. This runs once when a run starts,
	 * never from an overlay or tick, and deliberately reserves a few slots for the transport
	 * items that only arrive with the Shortest Path results.
	 */
	public boolean requiresBankStop(Set<PatchType> types, Map<String, PatchState> states,
		List<PatchDefinition> route)
	{
		List<BankSupplyLine> lines = plan(types, states, route, Collections.emptyList(),
			Collections.emptyList(), 0, 0);
		return startingSlots(lines) + TELEPORT_SLOT_RESERVE > INVENTORY_SLOTS;
	}

	/** Inventory slots occupied by the first withdrawal, excluding equipped items. */
	public int startingSlots(List<BankSupplyLine> lines)
	{
		int slots = 0;
		for (BankSupplyLine line : lines)
		{
			if (line.wear || line.need <= 0)
			{
				continue;
			}
			ItemComposition definition = line.itemIds.length == 0 ? null
				: itemManager.getItemComposition(line.itemIds[0]);
			boolean stacks = line.noted || (definition != null && definition.isStackable());
			slots += stacks ? 1 : Math.max(1, line.need);
		}
		return slots;
	}

	/** The second bank tab only shows what is still missing after the first part. */
	public List<BankSupplyLine> remainingOnly(List<BankSupplyLine> lines)
	{
		List<BankSupplyLine> remaining = new ArrayList<>();
		for (BankSupplyLine line : lines)
		{
			int need = Math.max(0, line.need - line.carried);
			if (need <= 0)
			{
				continue;
			}
			if (need == line.need)
			{
				remaining.add(line);
				continue;
			}
			remaining.add(new BankSupplyLine(line.group, line.name, need, line.have, line.carried,
				line.itemIds, line.where, line.equipmentSlot, line.wear, line.noted, line.details));
		}
		return remaining;
	}

	/** True when the patch should be protected with a paid farmer instead of compost. */
	public boolean payProtectionFor(PatchDefinition patch)
	{
		switch (patch.getType())
		{
			case TREE:
				return config.payProtectionTrees();
			case FRUIT_TREE:
				return config.payProtectionFruitTrees();
			case HARDWOOD_TREE:
				return config.payProtectionHardwood();
			default:
				return true;
		}
	}

	/** Number of visited patches that still need a planting, and therefore one compost use. */
	private int plantablePatches(List<PatchDefinition> route, Map<String, PatchState> states,
		Instant now)
	{
		int count = 0;
		for (PatchDefinition patch : route)
		{
			PatchState state = states.get(patch.getId());
			if ((state == null || state.statusAt(now) != PatchState.Status.GROWING)
				&& usesCompost(patch))
			{
				count++;
			}
		}
		return count;
	}

	/** Trees choose one route: paid protection or compost, not both. */
	private boolean usesCompost(PatchDefinition patch)
	{
		switch (patch.getType())
		{
			case TREE:
			case FRUIT_TREE:
			case HARDWOOD_TREE:
				return !payProtectionFor(patch);
			default:
				return true;
		}
	}

	private static boolean hasWeeds(List<PatchDefinition> route, Map<String, PatchState> states)
	{
		for (PatchDefinition patch : route)
		{
			PatchState state = states.get(patch.getId());
			if (state != null && state.isWeedy())
			{
				return true;
			}
		}
		return false;
	}

	/** Compost or bottomless bucket the player should use before planting. */
	public String compostItemName()
	{
		if (config.bottomlessCompostBucket())
		{
			return "Bottomless compost bucket";
		}
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		if (owns(bank, inventory, worn, ItemID.BUCKET_ULTRACOMPOST))
		{
			return "Ultracompost";
		}
		if (owns(bank, inventory, worn, ItemID.BUCKET_SUPERCOMPOST))
		{
			return "Supercompost";
		}
		return "Compost";
	}

	private boolean owns(ItemContainer bank, ItemContainer inventory, ItemContainer worn,
		int itemId)
	{
		return count(bank, itemId) + count(inventory, itemId) + count(worn, itemId) > 0;
	}

	/** Resolves an item name for the current-step overlays. */
	public int[] itemIdsFor(String name)
	{
		if (name == null || name.isEmpty())
		{
			return new int[0];
		}
		int[] explicit = explicitIds(name);
		return explicit.length > 0 ? explicit.clone() : resolve(name).clone();
	}

	/** Adds an item Shortest Path explicitly says the route needs to pick up. */
	private void addRequiredItem(Map<String, MutableLine> lines, Map<String, Integer> runeNeeds,
		int itemId)
	{
		ItemComposition def = itemManager.getItemComposition(itemId);
		if (def == null)
		{
			return;
		}
		int id = itemId;
		if (def.getNote() != 0 && def.getLinkedNoteId() > 0)
		{
			id = def.getLinkedNoteId();
			def = itemManager.getItemComposition(id);
		}
		String name = def.getName();
		String lower = name.toLowerCase(Locale.ROOT);
		if (isCombination(name))
		{
			for (String[] combo : COMBINATION_RUNES)
			{
				if (combo[0].equalsIgnoreCase(name))
				{
					addRuneNeed(runeNeeds, combo[1], 1);
					if (combo.length > 2)
					{
						addRuneNeed(runeNeeds, combo[2], 1);
					}
					return;
				}
			}
		}
		if (lower.endsWith("rune") || lower.contains(" rune"))
		{
			addRuneNeed(runeNeeds, name, 1);
			return;
		}
		if (lower.equals("divine rune pouch") || lower.equals("rune pouch"))
		{
			return; // handled with the pouch contents by planRunes
		}
		for (MutableLine line : lines.values())
		{
			for (int existing : line.itemIds)
			{
				if (existing == id)
				{
					return;
				}
			}
		}
		addTravelUse(lines, name, new int[]{id});
	}

	private void addTransport(String display, Map<String, MutableLine> lines,
		Map<String, Integer> runeNeeds)
	{
		String lower = display.toLowerCase(Locale.ROOT);
		if (isFairyRingTransport(display, lower))
		{
			if (fairyRingStaffRequired)
			{
				addTravel(lines, "Dramen staff");
			}
			return;
		}
		if (lower.contains("soul wars") || lower.contains("minigame")
			|| lower.contains("grand exchange")
			|| lower.contains("spirit tree")
			|| lower.contains("tree gnome village") || lower.contains("walk")
			|| lower.contains("gnome glider") || lower.contains("canoe")
			|| lower.contains("charter") || lower.contains("boat")
			|| lower.contains("magic carpet") || lower.contains("home teleport"))
		{
			return;
		}

		if (lower.contains("ardougne cloak"))
		{
			addTravel(lines, "Ardougne cloak");
		}
		else if (lower.contains("explorer's ring"))
		{
			addTravel(lines, "Explorer's ring");
		}
		else if (lower.contains("ring of wealth"))
		{
			addChargedTravel(lines, "Ring of wealth");
		}
		else if (lower.contains("skills necklace"))
		{
			addChargedTravel(lines, "Skills necklace");
		}
		else if (lower.contains("slayer ring"))
		{
			addChargedTravel(lines, "Slayer ring");
		}
		else if (lower.contains("ring of dueling"))
		{
			addChargedTravel(lines, "Ring of dueling");
		}
		else if (lower.contains("games necklace"))
		{
			addChargedTravel(lines, "Games necklace");
		}
		else if (lower.contains("combat bracelet"))
		{
			addChargedTravel(lines, "Combat bracelet");
		}
		else if (lower.contains("amulet of glory"))
		{
			addChargedTravel(lines, "Amulet of glory");
		}
		else if (lower.contains("burning amulet"))
		{
			addChargedTravel(lines, "Burning amulet");
		}
		else if (lower.contains("digsite pendant"))
		{
			addChargedTravel(lines, "Digsite pendant");
		}
		else if (lower.contains("necklace of passage"))
		{
			addChargedTravel(lines, "Necklace of passage");
		}
		else if (lower.contains("xeric's talisman"))
		{
			addChargedTravel(lines, "Xeric's talisman");
		}
		else if (lower.contains("eternal teleport crystal"))
		{
			addTravelUse(lines, "Eternal teleport crystal",
				new int[]{ItemID.PRIF_TELEPORT_CRYSTAL});
		}
		else if (lower.contains("pendant of ates"))
		{
			addChargedTravel(lines, "Pendant of ates");
		}
		else if (lower.contains("rada's blessing"))
		{
			addTravel(lines, "Rada's blessing");
		}
		else if (lower.contains("quetzal"))
		{
			addChargedTravel(lines, "Quetzal whistle");
		}
		else if (lower.contains("farming cape"))
		{
			addTravel(lines, "Farming cape");
		}
		else if (lower.contains("royal seed pod"))
		{
			addTravel(lines, "Royal seed pod");
		}
		else if (lower.contains("ectophial"))
		{
			addTravel(lines, "Ectophial");
		}
		else if (lower.contains("icy basalt"))
		{
			addTravel(lines, "Icy basalt");
		}
		else if (lower.contains("stony basalt"))
		{
			addTravel(lines, "Stony basalt");
		}
		else if (lower.contains("teleport to house") || lower.contains("house teleport"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Teleport to house");
			}
			else
			{
				addRunes(runeNeeds, 1, 1, 1, 0, 0);
			}
		}
		else if (lower.contains("crystal teleport seed"))
		{
			addTravel(lines, "Crystal teleport seed");
		}
		else if (lower.contains("teleport crystal"))
		{
			addChargedTravel(lines, "Teleport crystal");
		}
		// Bare destination names (for example "Brimhaven" or "Ardougne") can come from
		// charter ships and boats. Only explicit tablet/teleport lines create a supply
		// requirement; otherwise the transport itself is free or paid in coins.
		else if (lower.contains("civitas"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Civitas illa Fortis teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 1, 1, 0);
			}
		}
		else if (lower.contains("kourend") || lower.contains("hosidius"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Kourend castle teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 0, 1, 1);
			}
		}
		else if (lower.contains("watchtower"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Watchtower teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 2, 0, 0);
			}
		}
		else if (lower.contains("kharyrll"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Kharyrll teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 0, 0, 0);
				addRuneNeed(runeNeeds, "Blood rune", 1);
			}
		}
		else if (lower.contains("fishing guild"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Fishing guild teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 3, 0, 0, 0, 10);
				addRuneNeed(runeNeeds, "Astral rune", 3);
			}
		}
		else if (lower.contains("varrock"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Varrock teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 3, 0, 1, 0);
			}
		}
		else if (lower.contains("lumbridge"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Lumbridge teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 3, 1, 0, 0);
			}
		}
		else if (lower.contains("falador"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Falador teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 3, 0, 0, 1);
			}
		}
		else if (lower.contains("camelot"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Camelot teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 5, 0, 0, 0);
			}
		}
		else if (lower.contains("ardougne"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Ardougne teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 0, 0, 2);
			}
		}
		else if (lower.contains("taverley"))
		{
			if (lower.contains("tablet") || lower.contains("teleport"))
			{
				addTravelUse(lines, "Taverley teleport",
					new int[]{ItemID.NZONE_TELETAB_TAVERLEY});
			}
		}
		else if (lower.contains("catherby"))
		{
			if (lower.contains("tablet"))
			{
				addTravelUse(lines, "Catherby teleport",
					new int[]{ItemID.LUNAR_TABLET_CATHERBY_TELEPORT});
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 3, 0, 0, 0, 10);
				addRuneNeed(runeNeeds, "Astral rune", 3);
			}
		}
		else if (isBrimhavenTabletTransport(lower))
		{
			addTravelUse(lines, "Brimhaven teleport",
				new int[]{ItemID.NZONE_TELETAB_BRIMHAVEN});
		}
		else if (lower.contains("fenkenstrain"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Fenkenstrain's castle teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 0, 1, 0, 0);
				addRuneNeed(runeNeeds, "Soul rune", 1);
			}
		}
		else if (lower.contains("draynor manor"))
		{
			addTravel(lines, "Draynor Manor");
		}
		else if (lower.contains("kharedst"))
		{
			addTravel(lines, "Kharedst's memoirs");
		}
		else if (lower.contains("harmony"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Harmony island teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 1, 0, 0, 0, 0);
				addRuneNeed(runeNeeds, "Nature rune", 1);
				addRuneNeed(runeNeeds, "Soul rune", 1);
			}
		}
		else if (lower.contains("trollheim"))
		{
			if (lower.contains("tablet"))
			{
				addTravel(lines, "Trollheim teleport");
			}
			else if (lower.contains("teleport"))
			{
				addRunes(runeNeeds, 2, 0, 0, 2, 0);
			}
		}
		else
		{
			String itemName = TravelItems.itemNameForTransport(display);
			if (itemName != null)
			{
				addTravel(lines, itemName);
			}
		}
	}

	/**
	 * A bare "Brimhaven" is the charter-ship destination. Only lines that explicitly name
	 * a tablet or teleport require the Brimhaven teleport tablet.
	 */
	static boolean isBrimhavenTabletTransport(String lower)
	{
		return lower.contains("brimhaven")
			&& (lower.contains("tablet") || lower.contains("teleport"));
	}

	static boolean isFairyRingTransport(String display, String lower)
	{
		if (lower.contains("fairy ring"))
		{
			return true;
		}
		int letters = 0;
		for (int i = 0; i < display.length(); i++)
		{
			char c = display.charAt(i);
			if (Character.isWhitespace(c))
			{
				continue;
			}
			if (c < 'A' || c > 'Z')
			{
				return false;
			}
			letters++;
		}
		return letters == 3;
	}

	private void addTravel(Map<String, MutableLine> lines, String name)
	{
		int[] ids = explicitIds(name);
		addTravelUse(lines, name, ids.length > 0 ? ids : resolve(name));
	}

	private void addChargedTravel(Map<String, MutableLine> lines, String name)
	{
		int[] ids = explicitIds(name);
		addTravelUse(lines, name, ids.length > 0 ? ids : resolveCharged(name));
	}

	private void addTravelUse(Map<String, MutableLine> lines, String name, int[] ids)
	{
		if (ids.length == 0)
		{
			ids = explicitIds(name);
		}
		if (ids.length == 0)
		{
			return;
		}
		String key = SupplyGroup.TRAVEL + ":" + name;
		MutableLine line = lines.get(key);
		if (line == null)
		{
			line = new MutableLine(SupplyGroup.TRAVEL, name, 1, ids, equipmentSlot(name), false);
			lines.put(key, line);
		}
		line.uses++;
	}

	public static int[] explicitIds(String name)
	{
		switch (name)
		{
			case "Explorer's ring":
				return new int[]{
					ItemID.LUMBRIDGE_RING_EASY, ItemID.LUMBRIDGE_RING_MEDIUM,
					ItemID.LUMBRIDGE_RING_HARD, ItemID.LUMBRIDGE_RING_ELITE
				};
			case "Ardougne cloak":
				return new int[]{
					ItemID.ARDY_CAPE_EASY, ItemID.ARDY_CAPE_MEDIUM,
					ItemID.ARDY_CAPE_HARD, ItemID.ARDY_CAPE_ELITE
				};
			case "Xeric's talisman":
				// The inert version cannot teleport; only the charged talisman is useful.
				return new int[]{ItemID.XERIC_TALISMAN};
			case "Digsite pendant":
				return new int[]{
					ItemID.NECKLACE_OF_DIGSITE_1, ItemID.NECKLACE_OF_DIGSITE_2,
					ItemID.NECKLACE_OF_DIGSITE_3, ItemID.NECKLACE_OF_DIGSITE_4,
					ItemID.NECKLACE_OF_DIGSITE_5
				};
			case "Axe":
				return new int[]{
					ItemID.BRONZE_AXE, ItemID.IRON_AXE, ItemID.STEEL_AXE, ItemID.BLACK_AXE,
					ItemID.MITHRIL_AXE, ItemID.ADAMANT_AXE, ItemID.RUNE_AXE, ItemID.DRAGON_AXE,
					ItemID.INFERNAL_AXE, ItemID.CRYSTAL_AXE, ItemID._3A_AXE,
					ItemID.TRAIL_GILDED_AXE, ItemID.SOULREAPER
				};
			case "Pendant of ates":
				return new int[]{ItemID.PENDANT_OF_ATES};
			case "Ring of wealth":
				return new int[]{
					ItemID.RING_OF_WEALTH_5, ItemID.RING_OF_WEALTH_4, ItemID.RING_OF_WEALTH_3,
					ItemID.RING_OF_WEALTH_2, ItemID.RING_OF_WEALTH_1
				};
			case "Skills necklace":
				return new int[]{
					ItemID.JEWL_NECKLACE_OF_SKILLS_6, ItemID.JEWL_NECKLACE_OF_SKILLS_5,
					ItemID.JEWL_NECKLACE_OF_SKILLS_4, ItemID.JEWL_NECKLACE_OF_SKILLS_3,
					ItemID.JEWL_NECKLACE_OF_SKILLS_2, ItemID.JEWL_NECKLACE_OF_SKILLS_1
				};
			case "Slayer ring":
				return new int[]{
					ItemID.SLAYER_RING_8, ItemID.SLAYER_RING_7, ItemID.SLAYER_RING_6,
					ItemID.SLAYER_RING_5, ItemID.SLAYER_RING_4, ItemID.SLAYER_RING_3,
					ItemID.SLAYER_RING_2, ItemID.SLAYER_RING_1, ItemID.SLAYER_RING_ETERNAL
				};
			case "Ring of dueling":
				return new int[]{
					ItemID.RING_OF_DUELING_8, ItemID.RING_OF_DUELING_7, ItemID.RING_OF_DUELING_6,
					ItemID.RING_OF_DUELING_5, ItemID.RING_OF_DUELING_4, ItemID.RING_OF_DUELING_3,
					ItemID.RING_OF_DUELING_2, ItemID.RING_OF_DUELING_1
				};
			case "Games necklace":
				return new int[]{
					ItemID.NECKLACE_OF_MINIGAMES_8, ItemID.NECKLACE_OF_MINIGAMES_7,
					ItemID.NECKLACE_OF_MINIGAMES_6, ItemID.NECKLACE_OF_MINIGAMES_5,
					ItemID.NECKLACE_OF_MINIGAMES_4, ItemID.NECKLACE_OF_MINIGAMES_3,
					ItemID.NECKLACE_OF_MINIGAMES_2, ItemID.NECKLACE_OF_MINIGAMES_1
				};
			case "Combat bracelet":
				return new int[]{
					ItemID.JEWL_BRACELET_OF_COMBAT_6, ItemID.JEWL_BRACELET_OF_COMBAT_5,
					ItemID.JEWL_BRACELET_OF_COMBAT_4, ItemID.JEWL_BRACELET_OF_COMBAT_3,
					ItemID.JEWL_BRACELET_OF_COMBAT_2, ItemID.JEWL_BRACELET_OF_COMBAT_1
				};
			case "Amulet of glory":
				return new int[]{
					ItemID.AMULET_OF_GLORY_6, ItemID.AMULET_OF_GLORY_5,
					ItemID.AMULET_OF_GLORY_4, ItemID.AMULET_OF_GLORY_3,
					ItemID.AMULET_OF_GLORY_2, ItemID.AMULET_OF_GLORY_1
				};
			case "Burning amulet":
				return new int[]{
					ItemID.BURNING_AMULET_5, ItemID.BURNING_AMULET_4, ItemID.BURNING_AMULET_3,
					ItemID.BURNING_AMULET_2, ItemID.BURNING_AMULET_1
				};
			case "Necklace of passage":
				return new int[]{
					ItemID.NECKLACE_OF_PASSAGE_5, ItemID.NECKLACE_OF_PASSAGE_4,
					ItemID.NECKLACE_OF_PASSAGE_3, ItemID.NECKLACE_OF_PASSAGE_2,
					ItemID.NECKLACE_OF_PASSAGE_1
				};
			case "Farming cape":
				return new int[]{
					ItemID.SKILLCAPE_FARMING, ItemID.SKILLCAPE_FARMING_TRIMMED
				};
			case "Royal seed pod":
				return new int[]{ItemID.MM2_ROYAL_SEED_POD};
			case "Rada's blessing":
				return new int[]{
					ItemID.ZEAH_BLESSING_EASY, ItemID.ZEAH_BLESSING_MEDIUM,
					ItemID.ZEAH_BLESSING_HARD, ItemID.ZEAH_BLESSING_ELITE
				};
			case "Quetzal whistle":
				// Quetzal whistles are untradeable, so itemManager.search() only returns their
				// tradeable blueprints. Use the real items explicitly.
				return new int[]{
					ItemID.HG_QUETZALWHISTLE_BASIC,
					ItemID.HG_QUETZALWHISTLE_ENHANCED,
					ItemID.HG_QUETZALWHISTLE_PERFECTED,
					ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE
				};
			case "Dramen staff":
				return new int[]{
					ItemID.DRAMEN_STAFF, ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF
				};
			case "Divine rune pouch":
				return new int[]{ItemID.DIVINE_RUNE_POUCH};
			case "Draynor Manor":
				return new int[]{ItemID.TELETAB_DRAYNOR};
			case "Fenkenstrain's Castle":
				return new int[]{ItemID.TELETAB_FENK};
			case "Fenkenstrain's castle teleport":
				return new int[]{ItemID.TELETAB_FENK};
			case "Harmony Island":
				return new int[]{ItemID.TELETAB_HARMONY};
			case "Harmony island teleport":
				return new int[]{ItemID.TELETAB_HARMONY};
			case "Salve Graveyard teleport":
				return new int[]{ItemID.TELETAB_SALVE};
			case "Kharedst's memoirs":
				return new int[]{ItemID.VEOS_KHAREDSTS_MEMOIRS};
			case "Teleport to house":
				return new int[]{ItemID.POH_TABLET_TELEPORTTOHOUSE};
			case "Icy basalt":
				return new int[]{ItemID.WEISS_TELEPORT_BASALT};
			case "Stony basalt":
				return new int[]{ItemID.STRONGHOLD_TELEPORT_BASALT};
			case "Taverley teleport":
				return new int[]{ItemID.NZONE_TELETAB_TAVERLEY};
			case "Brimhaven teleport":
				return new int[]{ItemID.NZONE_TELETAB_BRIMHAVEN};
			case "Catherby teleport":
				return new int[]{ItemID.LUNAR_TABLET_CATHERBY_TELEPORT};
			case "Kourend castle teleport":
				return new int[]{ItemID.POH_TABLET_KOURENDTELEPORT,
					ItemID.NZONE_TELETAB_KOUREND};
			case "Civitas illa Fortis teleport":
				return new int[]{ItemID.POH_TABLET_FORTISTELEPORT};
			case "Ectophial":
				return new int[]{ItemID.ECTOPHIAL};
			case "Crystal teleport seed":
				return new int[]{ItemID.PRIF_TELEPORT_SEED};
			case "Teleport crystal":
				return new int[]{
					ItemID.MOURNING_TELEPORT_CRYSTAL_5, ItemID.MOURNING_TELEPORT_CRYSTAL_4,
					ItemID.MOURNING_TELEPORT_CRYSTAL_3, ItemID.MOURNING_TELEPORT_CRYSTAL_2,
					ItemID.MOURNING_TELEPORT_CRYSTAL_1
				};
			default:
				return new int[0];
		}
	}

	/**
	 * Charge-based teleport jewellery has a base uncharged item plus numbered variants. Keep the
	 * numbered variants so the bank tab never plans an uncharged piece; if the search has no
	 * numbered variants (Xeric's talisman, for example), keep the charged base item.
	 */
	private int[] resolveCharged(String name)
	{
		int[] cached = chargedCache.get(name);
		if (cached != null)
		{
			return cached;
		}
		if ("Slayer ring".equalsIgnoreCase(name))
		{
			// Slayer rings are untradeable, so itemManager.search() can return nothing for
			// them. Include every charged variant and the eternal ring explicitly.
			int[] rings = {
				ItemID.SLAYER_RING_8, ItemID.SLAYER_RING_7, ItemID.SLAYER_RING_6,
				ItemID.SLAYER_RING_5, ItemID.SLAYER_RING_4, ItemID.SLAYER_RING_3,
				ItemID.SLAYER_RING_2, ItemID.SLAYER_RING_1, ItemID.SLAYER_RING_ETERNAL
			};
			chargedCache.put(name, rings);
			return rings;
		}
		List<ItemPrice> prices = itemManager.search(name);
		if (prices == null || prices.isEmpty())
		{
			int[] empty = new int[0];
			chargedCache.put(name, empty);
			return empty;
		}
		String query = name.toLowerCase(Locale.ROOT);
		List<ItemPrice> matching = new ArrayList<>();
		for (ItemPrice price : prices)
		{
			String itemName = itemManager.getItemComposition(price.getId()).getName()
				.toLowerCase(Locale.ROOT);
			if (matchesVariant(itemName, query))
			{
				matching.add(price);
			}
		}
		if (!matching.isEmpty())
		{
			prices = matching;
		}
		List<ItemPrice> unnoted = new ArrayList<>();
		for (ItemPrice price : prices)
		{
			if (itemManager.getItemComposition(price.getId()).getNote() == 0)
			{
				unnoted.add(price);
			}
		}
		if (unnoted.isEmpty())
		{
			unnoted = prices;
		}

		boolean hasNumberedVariants = false;
		List<Integer> charged = new ArrayList<>();
		for (ItemPrice price : unnoted)
		{
			String itemName = itemManager.getItemComposition(price.getId()).getName();
			String lower = itemName.toLowerCase(Locale.ROOT);
			if (lower.contains("uncharged") || lower.contains("empty"))
			{
				continue;
			}
			if (hasChargeSuffix(itemName))
			{
				hasNumberedVariants = true;
			}
			charged.add(price.getId());
		}
		if (hasNumberedVariants)
		{
			charged.removeIf(id -> !hasChargeSuffix(itemManager.getItemComposition(id).getName()));
		}
		if (charged.isEmpty())
		{
			return resolve(name);
		}
		int[] result = new int[charged.size()];
		for (int i = 0; i < charged.size(); i++)
		{
			result[i] = charged.get(i);
		}
		chargedCache.put(name, result);
		return result;
	}

	private static boolean matchesVariant(String itemName, String query)
	{
		return itemName.equals(query)
			|| itemName.startsWith(query + " ")
			|| itemName.startsWith(query + "(")
			|| (query.equals("quetzal whistle") && itemName.endsWith(" quetzal whistle"));
	}

	private static boolean hasChargeSuffix(String itemName)
	{
		int open = itemName.lastIndexOf('(');
		int close = itemName.lastIndexOf(')');
		if (open < 0 || close <= open + 1)
		{
			return false;
		}
		try
		{
			return Integer.parseInt(itemName.substring(open + 1, close).trim()) >= 0;
		}
		catch (NumberFormatException e)
		{
			return false;
		}
	}

	private void addRunes(Map<String, Integer> runeNeeds, int law, int air, int earth, int fire,
		int water)
	{
		addRuneNeed(runeNeeds, "Law rune", law);
		addElementalRunes(runeNeeds, air, earth, fire, water);
	}

	private void addElementalRunes(Map<String, Integer> runeNeeds, int air, int earth, int fire,
		int water)
	{
		addRuneNeed(runeNeeds, "Air rune", air);
		addRuneNeed(runeNeeds, "Water rune", water);
		addRuneNeed(runeNeeds, "Earth rune", earth);
		addRuneNeed(runeNeeds, "Fire rune", fire);
	}

	private static void addRuneNeed(Map<String, Integer> runeNeeds, String name, int need)
	{
		if (need > 0)
		{
			runeNeeds.merge(name, need, Integer::sum);
		}
	}

	private void addRuneLine(Map<String, MutableLine> lines, String name, int need)
	{
		if (need > 0)
		{
			add(lines, SupplyGroup.RUNES, name, need, resolve(name), false);
		}
	}

	/**
	 * Plans runes after all spell requirements are known. The pouch contents are used first, then
	 * combination runes from the bank/inventory, then whatever single runes remain.
	 */
	private void planRunes(Map<String, MutableLine> lines, Map<String, Integer> runeNeeds,
		ItemContainer bank, ItemContainer inventory, ItemContainer worn)
	{
		if (runeNeeds.isEmpty())
		{
			return;
		}
		Map<String, Integer> pouch = readRunePouch();
		int pouchId = pouchItemId(bank, inventory, worn);
		if (pouchId > 0)
		{
			lastPouchItemId = pouchId;
		}
		else if (!pouch.isEmpty())
		{
			// The bank container is unavailable while the bank is closed. The pouch
			// contents are still known, so reuse the last seen pouch item id (or the
			// normal pouch as a fallback) instead of silently dropping the pouch.
			pouchId = lastPouchItemId > 0 ? lastPouchItemId : ItemID.BH_RUNE_POUCH;
		}
		if (pouchId > 0 && !pouch.isEmpty())
		{
			boolean used = subtractPouch(runeNeeds, pouch);
			if (used)
			{
				String name = pouchName(pouchId);
				add(lines, SupplyGroup.TOOLS, name, 1, new int[]{pouchId}, false);
				setDetails(lines, SupplyGroup.TOOLS, name,
					pouchDetails(pouch, allNeedsMet(runeNeeds)));
			}
		}
		useCombinationRunes(lines, runeNeeds, bank, inventory, worn);
		for (Map.Entry<String, Integer> entry : runeNeeds.entrySet())
		{
			addRuneLine(lines, entry.getKey(), entry.getValue());
		}
	}

	private Map<String, Integer> readRunePouch()
	{
		Map<String, Integer> runes = new LinkedHashMap<>();
		EnumComposition runeEnum = client.getEnum(EnumID.RUNEPOUCH_RUNE);
		if (runeEnum == null)
		{
			return runes;
		}
		for (int i = 0; i < RUNE_POUCH_TYPE_VARBITS.length; i++)
		{
			int quantity = client.getVarbitValue(RUNE_POUCH_QTY_VARBITS[i]);
			int rune = client.getVarbitValue(RUNE_POUCH_TYPE_VARBITS[i]);
			if (quantity <= 0 || rune <= 0)
			{
				continue;
			}
			int itemId = runeEnum.getIntValue(rune);
			if (itemId <= 0)
			{
				continue;
			}
			int canonical = itemManager.canonicalize(itemId);
			String name = itemManager.getItemComposition(canonical).getName();
			runes.merge(name, quantity, Integer::sum);
		}
		return runes;
	}

	private boolean subtractPouch(Map<String, Integer> needs, Map<String, Integer> pouch)
	{
		Map<String, Integer> available = new LinkedHashMap<>(pouch);
		boolean used = consumeCombinations(needs, available, null, false);
		for (Map.Entry<String, Integer> entry : pouch.entrySet())
		{
			if (isCombination(entry.getKey()))
			{
				continue;
			}
			int need = needs.getOrDefault(entry.getKey(), 0);
			int cover = Math.min(need, entry.getValue());
			if (cover > 0)
			{
				needs.put(entry.getKey(), need - cover);
				used = true;
			}
		}
		return used;
	}

	private void useCombinationRunes(Map<String, MutableLine> lines, Map<String, Integer> needs,
		ItemContainer bank, ItemContainer inventory, ItemContainer worn)
	{
		Map<String, Integer> available = new LinkedHashMap<>();
		for (String[] combo : COMBINATION_RUNES)
		{
			int[] ids = resolve(combo[0]);
			int count = count(bank, ids) + count(inventory, ids) + count(worn, ids);
			if (count > 0)
			{
				available.put(combo[0], count);
			}
		}
		consumeCombinations(needs, available, lines, true);
	}

	/**
	 * Consumes combination runes from {@code available}. A two-element combination first covers a
	 * pair when both elements are needed; otherwise it can still cover one needed element, since
	 * either component may be used. This is what lets a pouch's lava/mist runes cover a spell that
	 * only needs one of their elements.
	 */
	private boolean consumeCombinations(Map<String, Integer> needs,
		Map<String, Integer> available, Map<String, MutableLine> lines, boolean addLines)
	{
		boolean used = false;
		boolean progress = true;
		int guard = 0;
		while (progress)
		{
			if (++guard > 10000)
			{
				log.warn("Combination rune planning aborted after {} iterations", guard);
				break;
			}
			progress = false;
			int best = -1;
			int bestCover = 0;
			boolean bestBoth = false;
			for (int i = 0; i < COMBINATION_RUNES.length; i++)
			{
				String name = COMBINATION_RUNES[i][0];
				int quantity = available.getOrDefault(name, 0);
				if (quantity <= 0)
				{
					continue;
				}
				String first = COMBINATION_RUNES[i][1];
				int needFirst = needs.getOrDefault(first, 0);
				if (COMBINATION_RUNES[i].length == 2)
				{
					int cover = Math.min(quantity, needFirst);
					if (cover > bestCover)
					{
						best = i;
						bestCover = cover;
						bestBoth = false;
					}
					continue;
				}
				String second = COMBINATION_RUNES[i][2];
				int needSecond = needs.getOrDefault(second, 0);
				int both = Math.min(quantity, Math.min(needFirst, needSecond));
				int single = (needFirst > 0 ^ needSecond > 0)
					? Math.min(quantity, Math.max(needFirst, needSecond)) : 0;
				if (both > 0)
				{
					if (both > bestCover || !bestBoth)
					{
						best = i;
						bestCover = both;
						bestBoth = true;
					}
				}
				else if (!bestBoth && single > bestCover)
				{
					best = i;
					bestCover = single;
					bestBoth = false;
				}
			}
			if (best >= 0)
			{
				String name = COMBINATION_RUNES[best][0];
				String first = COMBINATION_RUNES[best][1];
				if (bestBoth)
				{
					String second = COMBINATION_RUNES[best][2];
					needs.put(first, needs.getOrDefault(first, 0) - bestCover);
					needs.put(second, needs.getOrDefault(second, 0) - bestCover);
				}
				else if (COMBINATION_RUNES[best].length > 2)
				{
					// A combination rune can cover either component when only one is
					// needed. Subtract from the component that is actually needed, not
					// always from the first one; otherwise the second need never drops
					// and a large bank stack is consumed one rune per iteration.
					String second = COMBINATION_RUNES[best][2];
					if (needs.getOrDefault(first, 0) > 0)
					{
						needs.put(first, needs.getOrDefault(first, 0) - bestCover);
					}
					else if (needs.getOrDefault(second, 0) > 0)
					{
						needs.put(second, needs.getOrDefault(second, 0) - bestCover);
					}
				}
				else
				{
					needs.put(first, needs.getOrDefault(first, 0) - bestCover);
				}
				available.put(name, available.getOrDefault(name, 0) - bestCover);
				if (addLines)
				{
					addRuneLine(lines, name, bestCover);
				}
				used = true;
				progress = true;
			}
		}
		return used;
	}

	private static boolean isCombination(String name)
	{
		for (String[] combo : COMBINATION_RUNES)
		{
			if (combo[0].equalsIgnoreCase(name))
			{
				return true;
			}
		}
		return false;
	}

	private int pouchItemId(ItemContainer bank, ItemContainer inventory, ItemContainer worn)
	{
		for (int id : RUNE_POUCH_IDS)
		{
			if (count(bank, id) + count(inventory, id) + count(worn, id) > 0)
			{
				return id;
			}
		}
		return 0;
	}

	private static String pouchName(int itemId)
	{
		return itemId == ItemID.BH_RUNE_POUCH || itemId == ItemID.BH_RUNE_POUCH_TROUVER
			? "Rune pouch" : "Divine rune pouch";
	}

	private static boolean allNeedsMet(Map<String, Integer> needs)
	{
		for (int need : needs.values())
		{
			if (need > 0)
			{
				return false;
			}
		}
		return true;
	}

	private static String pouchDetails(Map<String, Integer> pouch, boolean complete)
	{
		StringBuilder details = new StringBuilder("Holds ");
		boolean first = true;
		for (Map.Entry<String, Integer> entry : pouch.entrySet())
		{
			if (!first)
			{
				details.append(", ");
			}
			details.append(entry.getValue()).append(' ').append(entry.getKey());
			first = false;
		}
		details.append(complete
			? "; covers the run's spell runes."
			: "; covers part of the run's spell runes.");
		return details.toString();
	}

	private static void setDetails(Map<String, MutableLine> lines, SupplyGroup group, String name,
		String details)
	{
		MutableLine line = lines.get(group + ":" + name);
		if (line != null)
		{
			line.details = details;
		}
	}

	private static void addDivingGear(Map<String, MutableLine> lines)
	{
		add(lines, SupplyGroup.TOOLS, "Fishbowl helmet", 1,
			new int[]{ItemID.HUNDRED_PIRATE_DIVING_HELMET, ItemID.UPGRADED_DIVING_HELMET}, false);
		add(lines, SupplyGroup.TOOLS, "Diving apparatus", 1,
			new int[]{ItemID.HUNDRED_PIRATE_DIVING_BACKPACK, ItemID.UPGRADED_DIVING_BACKPACK}, false);
		add(lines, SupplyGroup.TOOLS, "Flippers", 1,
			new int[]{ItemID.MUDSKIPPER_FLIPPERS, ItemID.DARK_FLIPPERS}, false);
	}

	private static final int[] STAMINA_IDS = {
		ItemID._4DOSESTAMINA, ItemID._3DOSESTAMINA, ItemID._2DOSESTAMINA, ItemID._1DOSESTAMINA
	};
	private static final int[] EXTENDED_STAMINA_IDS = {
		ItemID._4DOSE2STAMINA, ItemID._3DOSE2STAMINA, ItemID._2DOSE2STAMINA,
		ItemID._1DOSE2STAMINA
	};

	private void addStaminaRecommendation(Map<String, MutableLine> lines, ItemContainer bank,
		ItemContainer inventory, ItemContainer worn, int totalTiles)
	{
		if (totalTiles <= 0)
		{
			return;
		}
		int energy = Math.max(0, Math.min(10000, client.getEnergy()));
		int weight = Math.max(0, Math.min(64, client.getWeight()));
		int agility = client.getRealSkillLevel(Skill.AGILITY);
		double drainPerTick = (60.0 + (67.0 * weight / 64.0)) * (1.0 - (agility / 300.0));
		double drainPerTile = Math.max(0.01, drainPerTick / 2.0);
		int baseTiles = (int) Math.floor(energy / drainPerTile);
		if (totalTiles <= baseTiles)
		{
			return;
		}
		boolean extended = hasAny(EXTENDED_STAMINA_IDS, bank, inventory, worn);
		int[] ids = extended ? EXTENDED_STAMINA_IDS : STAMINA_IDS;
		int effectTiles = extended ? 800 : 400;
		int doses = (totalTiles - baseTiles + effectTiles - 1) / effectTiles;
		int dosePerPotion = bestOwnedDose(ids, bank, inventory, worn);
		int potions = (doses + dosePerPotion - 1) / dosePerPotion;
		String name = extended ? "Extended stamina potion" : "Stamina potion";
		add(lines, SupplyGroup.RECOMMENDED, name, Math.max(1, potions), ids, false);
		setDetails(lines, SupplyGroup.RECOMMENDED, name,
			"~" + totalTiles + " tiles; ~" + doses + " doses");
	}

	private boolean hasAny(int[] ids, ItemContainer bank, ItemContainer inventory,
		ItemContainer worn)
	{
		for (int id : ids)
		{
			if (count(bank, id) + count(inventory, id) + count(worn, id) > 0)
			{
				return true;
			}
		}
		return false;
	}

	private int bestOwnedDose(int[] ids, ItemContainer bank, ItemContainer inventory,
		ItemContainer worn)
	{
		for (int i = 0; i < ids.length; i++)
		{
			int id = ids[i];
			if (count(bank, id) + count(inventory, id) + count(worn, id) > 0)
			{
				return 4 - i;
			}
		}
		return 4;
	}

	private void addCompost(Map<String, MutableLine> lines, ItemContainer bank,
		ItemContainer inventory, ItemContainer worn, int uses)
	{
		if (uses <= 0)
		{
			return;
		}
		if (config.bottomlessCompostBucket())
		{
			add(lines, SupplyGroup.TOOLS, "Bottomless compost bucket", 1,
				new int[]{ItemID.BOTTOMLESS_COMPOST_BUCKET_FILLED}, false);
			return;
		}

		int[] itemIds = {
			ItemID.BUCKET_ULTRACOMPOST,
			ItemID.BUCKET_SUPERCOMPOST,
			ItemID.BUCKET_COMPOST
		};
		String[] names = {"Ultracompost", "Supercompost", "Compost"};
		int chosen = 0;
		for (int i = 0; i < itemIds.length; i++)
		{
			if (count(bank, itemIds[i]) + count(inventory, itemIds[i])
				+ count(worn, itemIds[i]) > 0)
			{
				chosen = i;
				break;
			}
		}
		add(lines, SupplyGroup.TOOLS, names[chosen], uses, new int[]{itemIds[chosen]}, false);
	}

	private int[] resolve(String name)
	{
		int[] cached = resolveCache.get(name);
		if (cached != null)
		{
			return cached;
		}
		List<ItemPrice> prices = itemManager.search(name);
		if (prices == null || prices.isEmpty())
		{
			int[] empty = new int[0];
			resolveCache.put(name, empty);
			return empty;
		}
		List<ItemPrice> exact = new ArrayList<>();
		for (ItemPrice price : prices)
		{
			if (itemManager.getItemComposition(price.getId()).getName().equalsIgnoreCase(name))
			{
				exact.add(price);
			}
		}
		List<ItemPrice> candidates = exact.isEmpty() ? prices : exact;
		int[] unnoted = candidates.stream()
			.mapToInt(ItemPrice::getId)
			.filter(id -> itemManager.getItemComposition(id).getNote() == 0)
			.toArray();
		int[] result = unnoted.length > 0 ? unnoted
			: candidates.stream().mapToInt(ItemPrice::getId).toArray();
		resolveCache.put(name, result);
		return result;
	}

	private static void addCoins(Map<String, MutableLine> lines, int amount)
	{
		if (amount <= 0)
		{
			return;
		}
		for (MutableLine line : lines.values())
		{
			if ("Coins".equals(line.name))
			{
				line.need += amount;
				return;
			}
		}
		add(lines, SupplyGroup.PAYMENTS, "Coins", amount, new int[]{ItemID.COINS}, false);
	}

	private static void add(Map<String, MutableLine> lines, SupplyGroup group, String name, int need,
		int[] itemIds, boolean noted)
	{
		if (itemIds == null || itemIds.length == 0)
		{
			return;
		}
		String key = group + ":" + name;
		MutableLine line = lines.get(key);
		if (line == null)
		{
			lines.put(key, new MutableLine(group, name, need, itemIds, equipmentSlot(name), noted));
		}
		else
		{
			line.need += need;
		}
	}

	private int travelNeed(MutableLine line, ItemContainer bank, ItemContainer inventory,
		ItemContainer worn)
	{
		int capacity = capacityFor(line.name);
		if (capacity > 1)
		{
			int owned = bestOwnedCapacity(line.itemIds, bank, inventory, worn);
			if (owned > 0)
			{
				capacity = owned;
			}
		}
		if (capacity <= 0 || capacity == Integer.MAX_VALUE)
		{
			return 1;
		}
		return Math.max(1, (line.uses + capacity - 1) / capacity);
	}

	/** Uses per item; 0 means reusable, 1 means one use per item. */
	private static int capacityFor(String name)
	{
		switch (name)
		{
			case "Pendant of ates":
			case "Rada's blessing":
			case "Xeric's talisman":
			case "Ardougne cloak":
			case "Explorer's ring":
			case "Farming cape":
			case "Eternal teleport crystal":
			case "Royal seed pod":
			case "Dramen staff":
			case "Ectophial":
				return 0;
			case "Ring of wealth":
				return 5;
			case "Skills necklace":
				return 6;
			case "Slayer ring":
			case "Ring of dueling":
			case "Games necklace":
				return 8;
			case "Combat bracelet":
			case "Amulet of glory":
				return 6;
			case "Burning amulet":
			case "Digsite pendant":
			case "Necklace of passage":
			case "Teleport crystal":
			case "Crystal teleport seed":
			case "Quetzal whistle":
				return 5;
			default:
				return 1;
		}
	}

	private int bestOwnedCapacity(int[] itemIds, ItemContainer bank, ItemContainer inventory,
		ItemContainer worn)
	{
		int best = 0;
		for (int id : itemIds)
		{
			if (count(bank, id) + count(inventory, id) + count(worn, id) <= 0)
			{
				continue;
			}
			String itemName = itemManager.getItemComposition(id).getName();
			String lower = itemName.toLowerCase(Locale.ROOT);
			if (lower.contains("eternal")
				|| (lower.contains("quetzal") && lower.contains("(i)")))
			{
				return Integer.MAX_VALUE;
			}
			int charges = chargeValue(itemName);
			if (charges > 0)
			{
				best = Math.max(best, charges);
			}
			else if (lower.contains("perfected quetzal"))
			{
				best = Math.max(best, 50);
			}
			else if (lower.contains("enhanced quetzal"))
			{
				best = Math.max(best, 20);
			}
			else if (lower.contains("basic quetzal"))
			{
				best = Math.max(best, 5);
			}
		}
		return best;
	}

	private static int chargeValue(String itemName)
	{
		int open = itemName.lastIndexOf('(');
		int close = itemName.lastIndexOf(')');
		if (open < 0 || close <= open + 1)
		{
			return 0;
		}
		try
		{
			return Integer.parseInt(itemName.substring(open + 1, close).trim());
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}

	private static String equipmentSlot(String name)
	{
		switch (name)
		{
			case "Magic secateurs":
				return "weapon";
			case "Fishbowl helmet":
				return "head";
			case "Diving apparatus":
			case "Farming cape":
			case "Ardougne cloak":
				return "cape";
			case "Flippers":
				return "feet";
			case "Explorer's ring":
			case "Ring of wealth":
			case "Slayer ring":
			case "Ring of dueling":
				return "ring";
			case "Skills necklace":
			case "Xeric's talisman":
			case "Pendant of ates":
			case "Games necklace":
			case "Amulet of glory":
			case "Burning amulet":
			case "Digsite pendant":
			case "Necklace of passage":
				return "neck";
			case "Rada's blessing":
				return "ammo";
			case "Combat bracelet":
				return "hands";
			default:
				return null;
		}
	}

	private int count(ItemContainer container, int[] itemIds)
	{
		if (container == null)
		{
			return 0;
		}
		int total = 0;
		for (int itemId : itemIds)
		{
			total += count(container, itemId);
		}
		return total;
	}

	private int count(ItemContainer container, int itemId)
	{
		if (container == null)
		{
			return 0;
		}
		int total = positiveCount(container, itemId);
		ItemComposition def = itemManager.getItemComposition(itemId);
		if (def != null)
		{
			int noted = def.getLinkedNoteId();
			if (noted > 0 && noted != itemId)
			{
				total += positiveCount(container, noted);
			}
		}
		return total;
	}

	private static int positiveCount(ItemContainer container, int itemId)
	{
		Item[] items = container.getItems();
		if (items == null)
		{
			return 0;
		}
		int total = 0;
		for (Item item : items)
		{
			if (item != null && item.getId() == itemId && item.getQuantity() > 0)
			{
				total += item.getQuantity();
			}
		}
		return total;
	}

	private static final class MutableLine
	{
		private final SupplyGroup group;
		private final String name;
		private int need;
		private int uses;
		private final int[] itemIds;
		private final String equipmentSlot;
		private final boolean noted;
		private String details;

		private MutableLine(SupplyGroup group, String name, int need, int[] itemIds,
			String equipmentSlot, boolean noted)
		{
			this.group = group;
			this.name = name;
			this.need = need;
			this.itemIds = itemIds;
			this.equipmentSlot = equipmentSlot;
			this.noted = noted;
		}
	}
}
