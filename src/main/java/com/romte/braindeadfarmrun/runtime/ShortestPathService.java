package com.romte.braindeadfarmrun.runtime;

import com.romte.braindeadfarmrun.bank.SupplyPlanner;
import com.romte.braindeadfarmrun.data.CharterFares;
import com.romte.braindeadfarmrun.data.ShipFares;
import com.romte.braindeadfarmrun.data.TravelItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.http.api.item.ItemPrice;

/**
 * Uses Shortest Path's public plugin-message API to query the route for each stop and read the
 * transport hints it would use. The query uses the Bank + Inventory teleport-item setting.
 */
@Singleton
public class ShortestPathService
{
	private static final String NAMESPACE = "shortestpath";
	private static final String PLUGIN_CLASS = "shortestpath.ShortestPathPlugin";
	private static final String ID_PREFIX = "braindead-";
	private static final String PLAN_PREFIX = ID_PREFIX + "plan-";
	private static final int SPELLBOOK_STANDARD = 0;
	private static final int SPELLBOOK_ANCIENT = 1;
	private static final int SPELLBOOK_LUNAR = 2;
	private static final int SPELLBOOK_ARCEUUS = 3;

	private final EventBus eventBus;
	private final Client client;
	private final ConfigManager configManager;
	private final ItemManager itemManager;
	private final PluginManager pluginManager;
	private final Map<String, QueryResult> results = new ConcurrentHashMap<>();
	private final Map<String, QueryResult> planResults = new ConcurrentHashMap<>();
	private final Map<String, int[]> itemIdCache = new ConcurrentHashMap<>();
	private volatile int resultVersion;

	@Inject
	ShortestPathService(EventBus eventBus, Client client, ConfigManager configManager,
		ItemManager itemManager, PluginManager pluginManager)
	{
		this.eventBus = eventBus;
		this.client = client;
		this.configManager = configManager;
		this.itemManager = itemManager;
		this.pluginManager = pluginManager;
	}

	/**
	 * Called only from the START RUN click. Do not turn this into a periodic check.
	 */
	public boolean isInstalled()
	{
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (PLUGIN_CLASS.equals(plugin.getClass().getName())
				&& pluginManager.isPluginActive(plugin))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Ask Shortest Path to consider teleport items from the inventory (and optionally the bank),
	 * and block the tablets of spells the player can cast on their current spellbook so the route
	 * uses runes instead. Sending only the config override applies it without a displayed path.
	 */
	public void applyTeleportMode(boolean includeBank)
	{
		Map<String, Object> data = new HashMap<>();
		Map<String, Object> overrides = new HashMap<>();
		// Shortest Path coerces enum overrides by their display name, not enum constant name.
		overrides.put("useTeleportationItems",
			includeBank ? "Inventory and Bank" : "Inventory");
		overrides.put("includeBankPath", false);
		String blocked = blockedTabletsForSpellbook();
		if (!blocked.isEmpty())
		{
			String existing = configManager.getConfiguration(NAMESPACE, "blockedTeleportItems");
			if (existing != null && !existing.isBlank())
			{
				blocked = existing + "," + blocked;
			}
			overrides.put("blockedTeleportItems", blocked);
		}
		data.put("config", overrides);
		eventBus.post(new PluginMessage(NAMESPACE, "path", data));
	}

	private String blockedTabletsForSpellbook()
	{
		int spellbook = client.getVarbitValue(VarbitID.SPELLBOOK);
		int magic = client.getRealSkillLevel(Skill.MAGIC);
		StringBuilder blocked = new StringBuilder();
		switch (spellbook)
		{
			case SPELLBOOK_STANDARD:
				addBlockedTablet(blocked, magic, 25, null, 8007); // Varrock
				addBlockedTablet(blocked, magic, 31, null, 8008); // Lumbridge
				addBlockedTablet(blocked, magic, 37, null, 8009); // Falador
				addBlockedTablet(blocked, magic, 40, null, 8013); // Teleport to House
				addBlockedTablet(blocked, magic, 45, null, 8010); // Camelot
				addBlockedTablet(blocked, magic, 48, Quest.CLIENT_OF_KOUREND, 19651); // Kourend
				addBlockedTablet(blocked, magic, 51, Quest.PLAGUE_CITY, 8011); // Ardougne
				addBlockedTablet(blocked, magic, 54, Quest.TWILIGHTS_PROMISE, 28824); // Civitas
				addBlockedTablet(blocked, magic, 58, Quest.WATCHTOWER, 8012); // Watchtower
				addBlockedTablet(blocked, magic, 61, Quest.EADGARS_RUSE, 11747); // Trollheim
				break;
			case SPELLBOOK_ANCIENT:
				addBlockedTablet(blocked, magic, 54, Quest.DESERT_TREASURE_I, 12781); // Paddewwa
				addBlockedTablet(blocked, magic, 60, Quest.DESERT_TREASURE_I, 12782); // Senntisten
				addBlockedTablet(blocked, magic, 66, Quest.DESERT_TREASURE_I, 12779); // Kharyll
				addBlockedTablet(blocked, magic, 72, Quest.DESERT_TREASURE_I, 12780); // Lassar
				addBlockedTablet(blocked, magic, 78, Quest.DESERT_TREASURE_I, 12777); // Dareeyak
				addBlockedTablet(blocked, magic, 84, Quest.DESERT_TREASURE_I, 12776); // Carrallangar
				addBlockedTablet(blocked, magic, 90, Quest.DESERT_TREASURE_I, 12775); // Annakarl
				addBlockedTablet(blocked, magic, 96, Quest.DESERT_TREASURE_I, 12778); // Ghorrock
				break;
			case SPELLBOOK_LUNAR:
				addBlockedTablet(blocked, magic, 69, Quest.LUNAR_DIPLOMACY, 24949); // Moonclan
				addBlockedTablet(blocked, magic, 71, Quest.LUNAR_DIPLOMACY, 24951); // Ourania
				addBlockedTablet(blocked, magic, 72, Quest.LUNAR_DIPLOMACY, 24953); // Waterbirth
				addBlockedTablet(blocked, magic, 75, Quest.LUNAR_DIPLOMACY, 24955); // Barbarian
				addBlockedTablet(blocked, magic, 78, Quest.LUNAR_DIPLOMACY, 24957); // Khazard
				addBlockedTablet(blocked, magic, 85, Quest.LUNAR_DIPLOMACY, 24959); // Fishing Guild
				addBlockedTablet(blocked, magic, 87, Quest.LUNAR_DIPLOMACY, 24961); // Catherby
				addBlockedTablet(blocked, magic, 89, Quest.LUNAR_DIPLOMACY, 24963); // Ice Plateau
				break;
			case SPELLBOOK_ARCEUUS:
				if (Quest.A_KINGDOM_DIVIDED.getState(client) != QuestState.FINISHED)
				{
					break;
				}
				addBlockedTablet(blocked, magic, 17, null, 19615); // Draynor Manor
				addBlockedTablet(blocked, magic, 28, null, 19617); // Mind Altar
				addBlockedTablet(blocked, magic, 40, null, 19619); // Salve Graveyard
				addBlockedTablet(blocked, magic, 48, null, 19621); // Fenkenstrain's Castle
				addBlockedTablet(blocked, magic, 61, null, 19623); // West Ardougne
				addBlockedTablet(blocked, magic, 65, null, 19625); // Harmony Island
				addBlockedTablet(blocked, magic, 71, null, 19627); // Cemetery
				addBlockedTablet(blocked, magic, 83, null, 19629); // Barrows
				addBlockedTablet(blocked, magic, 90, null, 19631); // Ape Atoll
				break;
			default:
				break;
		}
		return blocked.toString();
	}

	private void addBlockedTablet(StringBuilder blocked, int magic, int requiredMagic, Quest quest,
		int tabletId)
	{
		if (magic < requiredMagic)
		{
			return;
		}
		if (quest != null && quest.getState(client) != QuestState.FINISHED)
		{
			return;
		}
		if (blocked.length() > 0)
		{
			blocked.append(',');
		}
		blocked.append(tabletId);
	}

	public void query(int index, WorldPoint start, WorldPoint target)
	{
		query(id(index), start, target);
	}

	/** Queries the Inventory-and-Bank result used to build the bank tab. */
	public void querySupply(int index, WorldPoint start, WorldPoint target)
	{
		query(planId(index), start, target);
	}

	private void query(String id, WorldPoint start, WorldPoint target)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("id", id);
		data.put("start", start);
		data.put("target", target);
		eventBus.post(new PluginMessage(NAMESPACE, "query", data));
	}

	public boolean hasResult(int index)
	{
		return results.containsKey(id(index)) || planResults.containsKey(planId(index));
	}

	/** True only after the inventory-only navigation query for this leg has returned. */
	public boolean hasNavigationResult(int index)
	{
		return results.containsKey(id(index));
	}

	private QueryResult resultFor(int index)
	{
		QueryResult result = results.get(id(index));
		return result != null ? result : planResults.get(planId(index));
	}

	public boolean reached(int index)
	{
		QueryResult result = resultFor(index);
		return result != null && result.reached;
	}

	public List<String> transportsFor(int index)
	{
		QueryResult result = resultFor(index);
		return result == null ? Collections.emptyList() : result.transports;
	}

	public List<String> navigationTransportsFor(int index)
	{
		QueryResult result = results.get(id(index));
		return result == null ? Collections.emptyList() : result.transports;
	}

	public boolean navigationReached(int index)
	{
		QueryResult result = results.get(id(index));
		return result != null && result.reached;
	}

	public List<String> planTransportsFor(int index)
	{
		QueryResult result = planResults.get(planId(index));
		return result == null ? Collections.emptyList() : result.transports;
	}

	public List<Integer> missingItemsFor(int index)
	{
		QueryResult result = resultFor(index);
		return result == null ? Collections.emptyList() : result.missingItems;
	}

	public List<Integer> planMissingItemsFor(int index)
	{
		QueryResult result = planResults.get(planId(index));
		return result == null ? Collections.emptyList() : result.missingItems;
	}

	public int planPathTilesFor(int index)
	{
		QueryResult result = planResults.get(planId(index));
		return result == null ? 0 : result.pathTiles;
	}

	public int planCharterCoinsFor(int index)
	{
		QueryResult result = planResults.get(planId(index));
		return result == null ? 0 : result.charterCoins;
	}

	public void clearResults()
	{
		results.clear();
		planResults.clear();
	}

	/** Clears only the navigation result; the bank-plan result is kept. */
	public void clearResult(int index)
	{
		results.remove(id(index));
	}

	/** Increments only when a stored result actually changes, so callers can debounce. */
	public int resultVersion()
	{
		return resultVersion;
	}

	@Subscribe
	public void onPluginMessage(PluginMessage event)
	{
		if (!NAMESPACE.equals(event.getNamespace()) || !"result".equals(event.getName()))
		{
			return;
		}
		Map<String, Object> data = event.getData();
		if (data == null)
		{
			return;
		}
		Object id = data.get("id");
		Object resultTransports = data.get("transports");
		if (!(id instanceof String) || !((String) id).startsWith(ID_PREFIX)
			|| !(resultTransports instanceof List))
		{
			return;
		}

		boolean cabinFever = Quest.CABIN_FEVER.getState(client) == QuestState.FINISHED;
		List<String> lines = new ArrayList<>();
		int charterCoins = 0;
		for (Object entry : (List<?>) resultTransports)
		{
			if (entry instanceof Map)
			{
				Object display = ((Map<?, ?>) entry).get("displayInfo");
				if (display instanceof String && !((String) display).isEmpty()
					&& isTransportAvailable((String) display))
				{
					lines.add((String) display);
					charterCoins += transportCoins((Map<?, ?>) entry, cabinFever);
				}
			}
		}
		List<Integer> missingItems = new ArrayList<>();
		Object missing = data.get("missingItems");
		if (missing instanceof List)
		{
			for (Object entry : (List<?>) missing)
			{
				if (entry instanceof Integer)
				{
					missingItems.add((Integer) entry);
				}
			}
		}
		boolean reached = Boolean.TRUE.equals(data.get("reached"));
		int pathTiles = pathTiles(data.get("path"));
		QueryResult next = new QueryResult(reached, lines, missingItems, pathTiles,
			charterCoins);
		String resultId = (String) id;
		if (resultId.startsWith(PLAN_PREFIX))
		{
			QueryResult previous = planResults.put(resultId, next);
			if (!next.equals(previous))
			{
				resultVersion++;
			}
		}
		else
		{
			results.put(resultId, next);
		}
	}

	private static int transportCoins(Map<?, ?> entry, boolean cabinFever)
	{
		Object origin = entry.get("origin");
		Object destination = entry.get("destination");
		if (!(origin instanceof WorldPoint) || !(destination instanceof WorldPoint))
		{
			return 0;
		}
		WorldPoint from = (WorldPoint) origin;
		WorldPoint to = (WorldPoint) destination;
		int charterFare = CharterFares.fare(from.getX(), from.getY(), from.getPlane(),
			to.getX(), to.getY(), to.getPlane(), cabinFever);
		if (charterFare > 0)
		{
			return charterFare;
		}
		return ShipFares.fare(from.getX(), from.getY(), from.getPlane(), to.getX(), to.getY(),
			to.getPlane());
	}

	private static int pathTiles(Object path)
	{
		if (!(path instanceof List))
		{
			return 0;
		}
		int tiles = 0;
		WorldPoint previous = null;
		for (Object entry : (List<?>) path)
		{
			if (!(entry instanceof WorldPoint))
			{
				continue;
			}
			WorldPoint point = (WorldPoint) entry;
			if (previous != null && previous.getPlane() == point.getPlane()
				&& Math.abs(previous.getX() - point.getX())
					+ Math.abs(previous.getY() - point.getY()) == 1)
			{
				tiles++;
			}
			previous = point;
		}
		return tiles;
	}

	private boolean isTransportAvailable(String display)
	{
		String itemName = TravelItems.itemNameForTransport(display);
		if (itemName == null)
		{
			// Spell transports are gated by spellbook/runes, not by a teleport item.
			return true;
		}
		int[] ids = itemIds(itemName);
		if (ids.length == 0)
		{
			// If the item catalogue cannot resolve a name, leave the line visible rather than
			// hiding a valid transport. Known item names are covered by explicit IDs.
			return true;
		}
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		for (int id : ids)
		{
			if (count(bank, id) > 0 || count(inventory, id) > 0 || count(worn, id) > 0)
			{
				return true;
			}
		}
		return false;
	}

	private int[] itemIds(String name)
	{
		int[] cached = itemIdCache.get(name);
		if (cached != null)
		{
			return cached;
		}
		int[] explicit = SupplyPlanner.explicitIds(name);
		if (explicit.length > 0)
		{
			itemIdCache.put(name, explicit);
			return explicit;
		}
		List<ItemPrice> prices = itemManager.search(name);
		if (prices == null || prices.isEmpty())
		{
			int[] empty = new int[0];
			itemIdCache.put(name, empty);
			return empty;
		}
		LinkedHashSet<Integer> ids = new LinkedHashSet<>();
		for (ItemPrice price : prices)
		{
			ItemComposition definition = itemManager.getItemComposition(price.getId());
			if (definition == null || definition.getNote() != 0)
			{
				continue;
			}
			String itemName = definition.getName().toLowerCase(Locale.ROOT);
			if (itemName.contains("uncharged") || itemName.contains("empty")
				|| itemName.endsWith("(0)"))
			{
				continue;
			}
			ids.add(price.getId());
		}
		int[] result = new int[ids.size()];
		int index = 0;
		for (int id : ids)
		{
			result[index++] = id;
		}
		itemIdCache.put(name, result);
		return result;
	}

	private static int count(ItemContainer container, int itemId)
	{
		return container == null ? 0 : container.count(itemId);
	}

	private static String id(int index)
	{
		return ID_PREFIX + index;
	}

	private static String planId(int index)
	{
		return PLAN_PREFIX + index;
	}

	private static final class QueryResult
	{
		private final boolean reached;
		private final List<String> transports;
		private final List<Integer> missingItems;
		private final int pathTiles;
		private final int charterCoins;

		private QueryResult(boolean reached, List<String> transports, List<Integer> missingItems,
			int pathTiles, int charterCoins)
		{
			this.reached = reached;
			this.transports = Collections.unmodifiableList(transports);
			this.missingItems = Collections.unmodifiableList(missingItems);
			this.pathTiles = pathTiles;
			this.charterCoins = charterCoins;
		}

		@Override
		public boolean equals(Object other)
		{
			if (this == other)
			{
				return true;
			}
			if (!(other instanceof QueryResult))
			{
				return false;
			}
			QueryResult result = (QueryResult) other;
			return reached == result.reached && pathTiles == result.pathTiles
				&& charterCoins == result.charterCoins && transports.equals(result.transports)
				&& missingItems.equals(result.missingItems);
		}

		@Override
		public int hashCode()
		{
			return Objects.hash(reached, transports, missingItems, pathTiles, charterCoins);
		}
	}
}
