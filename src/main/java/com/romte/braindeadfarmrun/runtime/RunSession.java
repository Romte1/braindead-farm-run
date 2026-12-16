package com.romte.braindeadfarmrun.runtime;

import com.romte.braindeadfarmrun.bank.SupplyPlanner;
import com.romte.braindeadfarmrun.data.BankLocations;
import com.romte.braindeadfarmrun.data.BankStop;
import com.romte.braindeadfarmrun.data.Patches;
import com.romte.braindeadfarmrun.domain.patch.Crop;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import com.romte.braindeadfarmrun.domain.patch.PatchState;
import com.romte.braindeadfarmrun.domain.patch.PatchType;
import com.romte.braindeadfarmrun.planning.RoutePlanner;
import com.romte.braindeadfarmrun.planning.SeedSelector;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;

/**
 * The active farm run: selected patch types, visit order, and the next stop sent to Shortest
 * Path. The route advances automatically when the player reaches the current patch.
 */
@Singleton
public class RunSession
{
	private static final int ARRIVAL_RADIUS = 10;
	private static final WorldPoint SEAWEED_ACCESS = new WorldPoint(3764, 3899, 0);
	private static final int SEAWEED_REGION = 15008;
	private static final String PREFIX = "<col=00bfff>Braindead Farm Run:</col> ";
	private static final String FALADOR_DIARY_TEXT = "The gardener protects your tree for you, "
		+ "free of charge, as a token of gratitude for completing the Falador elite diary.";
	private static final Pattern COMPOST_APPLIED = Pattern.compile(
		"You treat the .+ with (?:ultra|super)?compost\\.");
	private static final Pattern COMPOST_ALREADY_APPLIED = Pattern.compile(
		"This .+ has already been (?:treated|fertilised) with (?:ultra|super)?compost.*");
	private static final Pattern PAYMENT_MADE = Pattern.compile(
		"You pay the gardener .+ to protect the patch\\.");

	private final Client client;
	private final ClientThread clientThread;
	private final EventBus eventBus;
	private final ShortestPathService shortestPath;
	private final PatchTracker patchTracker;
	private final ItemManager itemManager;
	private final SeedSelector seedSelector;
	private final SupplyPlanner supplyPlanner;
	private final PatchAccess patchAccess;
	private volatile List<PatchDefinition> route = Collections.emptyList();
	private volatile Set<PatchType> selectedTypes = Collections.unmodifiableSet(
		EnumSet.allOf(PatchType.class));
	private volatile int index;
	private volatile boolean active;
	private volatile boolean preparing;
	private volatile boolean routeReady;
	private volatile boolean atStop;
	private volatile List<String> currentTasks = Collections.emptyList();
	private final Set<String> compostedPatches = new HashSet<>();
	private final Set<String> paidPatches = new HashSet<>();
	private StopGuide guide;
	private volatile WorldPoint stopNavigationPoint;
	private volatile int splitIndex = -1;
	private volatile boolean bankStopPending;
	private volatile boolean bankDone;
	private volatile BankStop bankStop;
	private WorldPoint lastTarget;
	private int inventoryVersion;
	private long observedPatchVersion = -1;
	private int observedInventoryVersion = -1;

	@Inject
	RunSession(Client client, ClientThread clientThread, EventBus eventBus,
		ShortestPathService shortestPath, PatchTracker patchTracker, ItemManager itemManager,
		SeedSelector seedSelector, SupplyPlanner supplyPlanner, PatchAccess patchAccess)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.eventBus = eventBus;
		this.shortestPath = shortestPath;
		this.patchTracker = patchTracker;
		this.itemManager = itemManager;
		this.seedSelector = seedSelector;
		this.supplyPlanner = supplyPlanner;
		this.patchAccess = patchAccess;
	}

	public void start(Set<PatchType> types)
	{
		preparing = true;
		setSelectedTypes(types);
		clientThread.invokeLater(() -> startOnClientThread(types));
	}

	public boolean isPreparing()
	{
		return preparing;
	}

	public void setPreparing(boolean preparing)
	{
		this.preparing = preparing;
	}

	public void setSelectedTypes(Set<PatchType> types)
	{
		Set<PatchType> copy = types.isEmpty() ? EnumSet.noneOf(PatchType.class)
			: EnumSet.copyOf(types);
		selectedTypes = Collections.unmodifiableSet(copy);
	}

	public Set<PatchType> selectedTypes()
	{
		return selectedTypes;
	}

	public List<PatchDefinition> stops()
	{
		return route;
	}

	/** Patches whose supplies belong to the bank tab that is currently open. */
	public List<PatchDefinition> planStops()
	{
		List<PatchDefinition> current = route;
		int from = currentPartStart();
		int to = Math.min(currentPartEnd(), current.size());
		return from >= to ? Collections.emptyList() : current.subList(from, to);
	}

	/** Transport hints for the current bank part only. */
	public List<String> planTeleportLines()
	{
		int from = currentPartStart();
		int to = Math.min(currentPartEnd(), route.size());
		List<String> all = new ArrayList<>();
		for (int i = from; i < to; i++)
		{
			all.addAll(shortestPath.planTransportsFor(i));
		}
		return all;
	}

	/** Extra items Shortest Path needs for the current bank part only. */
	public List<Integer> planRequiredItems()
	{
		int from = currentPartStart();
		int to = Math.min(currentPartEnd(), route.size());
		LinkedHashSet<Integer> all = new LinkedHashSet<>();
		for (int i = from; i < to; i++)
		{
			all.addAll(shortestPath.planMissingItemsFor(i));
		}
		return new ArrayList<>(all);
	}

	public int planCharterCoins()
	{
		int from = currentPartStart();
		int to = Math.min(currentPartEnd(), route.size());
		int total = 0;
		for (int i = from; i < to; i++)
		{
			total += shortestPath.planCharterCoinsFor(i);
		}
		return total;
	}

	/** Walking distance for the complete route, from the bank-planning results. */
	public int planTotalTiles()
	{
		int total = 0;
		for (int i = 0; i < route.size(); i++)
		{
			total += shortestPath.planPathTilesFor(i);
		}
		return total;
	}

	public int currentIndex()
	{
		return index;
	}

	public boolean isSplitRun()
	{
		return splitIndex > 0 && splitIndex < route.size();
	}

	private int firstPartEnd()
	{
		return isSplitRun() ? splitIndex : route.size();
	}

	public boolean isBankStopPending()
	{
		return bankStopPending;
	}

	public boolean isSecondPart()
	{
		return isSplitRun() && (bankDone || bankStopPending || index >= splitIndex);
	}

	public String bankStopName()
	{
		return bankStop == null ? null : bankStop.getName();
	}

	public WorldPoint bankStopPoint()
	{
		return bankStop == null ? null
			: new WorldPoint(bankStop.getX(), bankStop.getY(), bankStop.getPlane());
	}

	private int currentPartStart()
	{
		return isSecondPart() ? splitIndex : 0;
	}

	private int currentPartEnd()
	{
		return isSecondPart() ? route.size() : firstPartEnd();
	}

	public boolean isAtStop()
	{
		return atStop;
	}

	/** Steps for the current patch, based on its tracked state. */
	public List<String> currentTasks()
	{
		return currentTasks;
	}

	private void beginStop()
	{
		if (!active || index >= route.size())
		{
			guide = null;
			currentTasks = Collections.emptyList();
			return;
		}
		PatchDefinition patch = route.get(index);
		PatchState state = patchTracker.snapshot().get(patch.getId());
		guide = new StopGuide(patch, state, seedSelector.cropFor(patch.getType()),
			supplyPlanner.compostItemName(), compostedPatches.contains(patch.getId()),
			supplyPlanner.hasFreeProtection(patch), supplyPlanner.payProtectionFor(patch));
		if (paidPatches.contains(patch.getId()))
		{
			guide.onPayment();
		}
		stopNavigationPoint = navigationPoint(patch);
		updateCurrentTasks();
	}

	private void updateCurrentTasks()
	{
		if (!active || index >= route.size() || guide == null)
		{
			currentTasks = Collections.emptyList();
			return;
		}
		PatchDefinition patch = route.get(index);
		if (patch.getType() == PatchType.SEAWEED && !atStop)
		{
			currentTasks = Collections.unmodifiableList(seaweedApproachTasks());
			return;
		}
		PatchState state = patchTracker.stateFor(patch);
		boolean checkProtected = guide.phase() == StopGuide.Phase.PAY
			|| guide.phase() == StopGuide.Phase.PLANT;
		guide.update(state, checkProtected && patchTracker.isProtected(patch));
		if (guide.phase() == StopGuide.Phase.PLANT && guide.currentItemName() == null)
		{
			guide.setPlantItemName(findInventoryPlantItem(patch));
		}
		currentTasks = Collections.unmodifiableList(guide.stepLines());
	}

	private void advanceStop()
	{
		if (!active || index >= route.size())
		{
			return;
		}
		atStop = false;
		index++;
		if (isSplitRun() && !bankDone && index == splitIndex)
		{
			beginBankStop();
			return;
		}
		if (index >= route.size())
		{
			finish();
			return;
		}
		beginStop();
		refreshRouteFromPlayer(true);
	}

	private void beginBankStop()
	{
		bankStopPending = true;
		atStop = false;
		guide = null;
		stopNavigationPoint = bankStopPoint();
		currentTasks = Collections.unmodifiableList(List.of(
			"Withdraw the second-part supplies from the bank tab.",
			"Close the bank to continue."));
		sendBankTarget();
		message("Run part 1 complete. Bank stop: " + bankStopName()
			+ ". Withdraw the second-part supplies, then close the bank.");
	}

	private void sendBankTarget()
	{
		WorldPoint point = bankStopPoint();
		if (point == null)
		{
			return;
		}
		Map<String, Object> data = new HashMap<>();
		data.put("target", point);
		eventBus.post(new PluginMessage("shortestpath", "path", data));
		lastTarget = point;
	}

	/** Called on the client thread after the second bank visit is closed. */
	public void resumeAfterBank()
	{
		clientThread.invokeLater(() ->
		{
			if (!active || !bankStopPending)
			{
				return;
			}
			bankStopPending = false;
			bankDone = true;
			index = splitIndex;
			atStop = false;
			routeReady = true;
			beginStop();
			refreshRouteFromPlayer(false);
			if (index < route.size())
			{
				message("Bank stop complete. Next: " + route.get(index).getDisplayName());
			}
		});
	}

	public List<String> teleportsFor(int stopIndex)
	{
		List<String> lines = routeReady && stopIndex == index
			? shortestPath.navigationTransportsFor(stopIndex)
			: shortestPath.transportsFor(stopIndex);
		if (lines.isEmpty())
		{
			return Collections.emptyList();
		}
		if (!routeReady || stopIndex != index)
		{
			// Before the bank closes, and for legs that have not been requeried with the
			// final inventory yet, show the destination teleport rather than the bank-visit
			// hop from the supply-mode result.
			return Collections.singletonList(lastDestinationTransport(lines));
		}
		return lines;
	}

	private static String lastDestinationTransport(List<String> lines)
	{
		for (int i = lines.size() - 1; i >= 0; i--)
		{
			String line = lines.get(i);
			String lower = line.toLowerCase(Locale.ROOT);
			if (!lower.contains("walk") && !lower.contains("soul wars")
				&& !lower.contains("grand exchange"))
			{
				return line;
			}
		}
		return lines.get(lines.size() - 1);
	}

	/** True when every remaining stop has a Shortest Path result for the current mode. */
	public boolean allResultsReady()
	{
		if (!active)
		{
			return false;
		}
		int end = Math.min(currentPartEnd(), route.size());
		for (int i = index; i < end; i++)
		{
			if (!shortestPath.hasResult(i))
			{
				return false;
			}
		}
		return true;
	}

	public boolean hasShortestPathResult(int stopIndex)
	{
		if (!routeReady)
		{
			return false;
		}
		return stopIndex == index ? shortestPath.hasNavigationResult(stopIndex)
			: shortestPath.hasResult(stopIndex);
	}

	public boolean reachedShortestPath(int stopIndex)
	{
		if (!routeReady)
		{
			return false;
		}
		return stopIndex == index ? shortestPath.navigationReached(stopIndex)
			: shortestPath.reached(stopIndex);
	}

	public boolean routeReady()
	{
		return routeReady;
	}

	public void stop()
	{
		clientThread.invokeLater(() -> stopOnClientThread(true));
	}

	/** Logout/disconnect cleanup: do not write to chat while the player is gone. */
	public void stopForLogout()
	{
		clientThread.invokeLater(() -> stopOnClientThread(false));
	}

	/** Rebuild the route queries when the player changes spellbook during a run. */
	public void refreshTeleportPreference()
	{
		requeryCurrentStop();
	}

	/** Recompute the current leg after the bank closes, using the supplies now carried. */
	public void refreshRouteForInventory()
	{
		if (!active)
		{
			return;
		}
		routeReady = true;
		requeryCurrentStop();
	}

	private void refreshRouteFromPlayer(boolean announce)
	{
		if (!active || index >= route.size())
		{
			return;
		}
		Player player = client.getLocalPlayer();
		WorldPoint start = player == null ? null : player.getWorldLocation();
		if (start == null)
		{
			sendCurrentTarget(announce);
			return;
		}
		shortestPath.applyTeleportMode(false);
		shortestPath.clearResult(index);
		shortestPath.query(index, start, navigationPoint(route.get(index)));
		sendCurrentTarget(announce);
	}

	private void requeryCurrentStop()
	{
		if (!active)
		{
			return;
		}
		clientThread.invokeLater(() ->
		{
			if (!active || index >= route.size())
			{
				return;
			}
			shortestPath.applyTeleportMode(!routeReady);
			if (routeReady)
			{
				// Only the current leg needs the inventory-only recalculation; the remaining
				// stops keep their supply-mode hints until the player advances to them.
				shortestPath.clearResult(index);
				sendCurrentTarget(false);
			}
			else
			{
				shortestPath.clearResults();
			}
			WorldPoint start;
			if (index == 0)
			{
				Player player = client.getLocalPlayer();
				start = player == null ? null : player.getWorldLocation();
			}
			else
			{
				start = navigationPoint(route.get(index - 1));
			}
			if (start != null)
			{
				if (routeReady)
				{
					shortestPath.query(index, start, navigationPoint(route.get(index)));
				}
				else
				{
					queryStops(index, start);
				}
			}
		});
	}

	public boolean isActive()
	{
		return active;
	}

	/** Name of the next stop, or null when no run is active. */
	public String nextStopName()
	{
		if (bankStopPending)
		{
			return "Bank stop: " + bankStopName();
		}
		List<PatchDefinition> current = route;
		int currentIndex = index;
		return active && currentIndex < current.size() ? current.get(currentIndex).getDisplayName() : null;
	}

	/** Current patch, or null when the run has finished. */
	public PatchDefinition currentPatch()
	{
		if (bankStopPending)
		{
			return null;
		}
		List<PatchDefinition> current = route;
		int currentIndex = index;
		return active && currentIndex >= 0 && currentIndex < current.size()
			? current.get(currentIndex) : null;
	}

	/** True when the current checklist action is talking to the patch farmer. */
	public boolean currentTargetIsFarmer()
	{
		return !isSeaweedApproach() && active && atStop && guide != null
			&& guide.isFarmerTarget();
	}

	/** Item the current checklist action needs, or null. */
	public String currentItemName()
	{
		return !isSeaweedApproach() && active && guide != null
			? guide.currentItemName() : null;
	}

	/** True while a seaweed run has not reached the underwater area yet. */
	public boolean isSeaweedApproach()
	{
		PatchDefinition patch = currentPatch();
		return patch != null && patch.getType() == PatchType.SEAWEED && !isUnderwater();
	}

	/** World point the player should walk or swim towards for the current stop. */
	public WorldPoint currentNavigationPoint()
	{
		if (bankStopPending)
		{
			return bankStopPoint();
		}
		PatchDefinition patch = currentPatch();
		if (patch != null && patch.getType() == PatchType.SEAWEED)
		{
			// The seaweed target changes when the player enters the underwater area.
			return navigationPoint(patch);
		}
		WorldPoint point = stopNavigationPoint;
		if (point != null)
		{
			return point;
		}
		return patch == null ? null : navigationPoint(patch);
	}

	private List<String> seaweedApproachTasks()
	{
		List<String> tasks = new ArrayList<>();
		if (!isUnderwater())
		{
			Player player = client.getLocalPlayer();
			WorldPoint location = player == null ? null : player.getWorldLocation();
			if (location == null || distance(location.getX(), location.getY(),
				SEAWEED_ACCESS.getX(), SEAWEED_ACCESS.getY()) > ARRIVAL_RADIUS)
			{
				tasks.add("Travel to the Fossil Island bank island.");
			}
			tasks.add("Dive from the rowboat.");
		}
		tasks.add("Swim south to the seaweed patch.");
		return tasks;
	}

	private boolean isUnderwater()
	{
		Player player = client.getLocalPlayer();
		WorldPoint location = player == null ? null : player.getWorldLocation();
		return location != null
			&& (location.getRegionID() == SEAWEED_REGION || location.getY() >= 10_000);
	}

	private WorldPoint navigationPoint(PatchDefinition patch)
	{
		if (patch.getType() == PatchType.SEAWEED && !isUnderwater())
		{
			return SEAWEED_ACCESS;
		}
		WorldPoint target = patchTracker.targetTileFor(patch);
		return target != null ? target : point(patch);
	}

	private String findInventoryPlantItem(PatchDefinition patch)
	{
		ItemContainer inventory = client.getItemContainer(InventoryID.INV);
		if (inventory == null || inventory.getItems() == null)
		{
			return null;
		}
		for (Item item : inventory.getItems())
		{
			if (item.getId() <= 0)
			{
				continue;
			}
			int canonical = itemManager.canonicalize(item.getId());
			String name = itemManager.getItemComposition(canonical).getName();
			for (Crop crop : Crop.values())
			{
				if (crop.getType() == patch.getType()
					&& crop.getPlantedItemName().equalsIgnoreCase(name))
				{
					return name;
				}
			}
		}
		return null;
	}

	public int remainingStops()
	{
		List<PatchDefinition> current = route;
		return active ? Math.max(0, current.size() - index) : 0;
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		int id = event.getContainerId();
		if (id == InventoryID.INV || id == InventoryID.WORN)
		{
			inventoryVersion++;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		handleGameTick();
	}

	private void handleGameTick()
	{
		if (!active)
		{
			return;
		}
		if (bankStopPending)
		{
			return;
		}
		List<PatchDefinition> current = route;
		int currentIndex = index;
		if (currentIndex >= current.size())
		{
			finish();
			return;
		}
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint location = player.getWorldLocation();
		if (location == null)
		{
			return;
		}
		PatchDefinition target = current.get(currentIndex);
		if (!atStop
			&& distance(location.getX(), location.getY(), target.getX(), target.getY()) <= ARRIVAL_RADIUS)
		{
			WorldPoint previousTarget = stopNavigationPoint;
			atStop = true;
			patchTracker.refresh(target);
			beginStop();
			if (previousTarget != null && !previousTarget.equals(stopNavigationPoint))
			{
				// The patch object and leprechaun are loaded now; move the displayed path to
				// the nearest usable tile instead of the static patch coordinate.
				sendCurrentTarget(false);
			}
			message("At " + target.getDisplayName()
				+ ". The next stop opens automatically when the steps are done.");
		}
		long patchVersion = patchTracker.stateVersion();
		int currentInventoryVersion = inventoryVersion;
		if (patchVersion != observedPatchVersion)
		{
			observedPatchVersion = patchVersion;
			observedInventoryVersion = currentInventoryVersion;
			refreshCurrentPatchState(target, location);
			observedPatchVersion = patchTracker.stateVersion();
			updateCurrentTasks();
		}
		else if (currentInventoryVersion != observedInventoryVersion)
		{
			observedInventoryVersion = currentInventoryVersion;
			updateCurrentTasks();
		}
		if (target.getType() == PatchType.SEAWEED && isUnderwater())
		{
			// Shortest Path cannot enter the underwater area; the world/minimap arrow takes over.
			clearPath();
		}
		advanceIfComplete();
	}

	private void refreshCurrentPatchState(PatchDefinition target, WorldPoint location)
	{
		if (!atStop || guide == null
			|| distance(location.getX(), location.getY(), target.getX(), target.getY())
				> ARRIVAL_RADIUS)
		{
			return;
		}
		PatchState before = patchTracker.stateFor(target);
		patchTracker.refresh(target);
		PatchState after = patchTracker.stateFor(target);
		if (before == null ? after == null : before.equals(after))
		{
			return;
		}
		WorldPoint previousTarget = stopNavigationPoint;
		beginStop();
		if (previousTarget != null && !previousTarget.equals(stopNavigationPoint))
		{
			sendCurrentTarget(false);
		}
	}

	private void advanceIfComplete()
	{
		if (active && atStop && guide != null && guide.isComplete())
		{
			advanceStop();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		String message = event.getMessage();
		if (event.getType() == ChatMessageType.GAMEMESSAGE && active && guide != null
			&& FALADOR_DIARY_TEXT.equals(message))
		{
			guide.onPayment();
			patchTracker.markPaid(route.get(index));
			updateCurrentTasks();
			advanceIfComplete();
			return;
		}
		if ((event.getType() == ChatMessageType.GAMEMESSAGE
			|| event.getType() == ChatMessageType.SPAM)
			&& active && guide != null)
		{
			if (PAYMENT_MADE.matcher(message).matches())
			{
				PatchDefinition patch = currentPatch();
				if (patch != null)
				{
					paidPatches.add(patch.getId());
				}
				guide.onPayment();
				patchTracker.markPaid(route.get(index));
				updateCurrentTasks();
				advanceIfComplete();
			}
			else if (guide.phase() == StopGuide.Phase.COMPOST
				&& (COMPOST_APPLIED.matcher(message).matches()
					|| COMPOST_ALREADY_APPLIED.matcher(message).matches()))
			{
				PatchDefinition patch = currentPatch();
				if (patch != null)
				{
					compostedPatches.add(patch.getId());
				}
				guide.onCompost();
				updateCurrentTasks();
			}
		}
	}

	private void startOnClientThread(Set<PatchType> types)
	{
		stopOnClientThread(false);
		supplyPlanner.refreshQuestState();
		observedPatchVersion = -1;
		observedInventoryVersion = -1;
		preparing = true;

		List<PatchDefinition> patches = new ArrayList<>();
		List<String> skipped = new ArrayList<>();
		for (PatchType type : types)
		{
			for (PatchDefinition patch : Patches.forType(type))
			{
				if (patchAccess.isAvailable(patch))
				{
					patches.add(patch);
				}
				else
				{
					skipped.add(patch.getDisplayName());
				}
			}
		}
		if (!skipped.isEmpty())
		{
			int shown = Math.min(6, skipped.size());
			String names = String.join(", ", skipped.subList(0, shown));
			message("Skipped " + skipped.size() + " inaccessible patch"
				+ (skipped.size() == 1 ? "" : "es") + ": " + names
				+ (skipped.size() > shown ? ", ..." : ""));
		}
		if (patches.isEmpty())
		{
			preparing = false;
			message("No patches selected.");
			return;
		}

		// Patches that are already growing have nothing to do on this run.
		Map<String, PatchState> states = patchTracker.snapshot();
		List<PatchDefinition> pending = new ArrayList<>();
		for (PatchDefinition patch : patches)
		{
			PatchState state = states.get(patch.getId());
			if (state != null && state.statusAt(Instant.now()) == PatchState.Status.GROWING)
			{
				continue;
			}
			pending.add(patch);
		}
		patches = pending;
		if (patches.isEmpty())
		{
			preparing = false;
			message("No patches need attention.");
			return;
		}

		int startX = patches.get(0).getX();
		int startY = patches.get(0).getY();
		Player player = client.getLocalPlayer();
		if (player != null && player.getWorldLocation() != null)
		{
			WorldPoint location = player.getWorldLocation();
			startX = location.getX();
			startY = location.getY();
		}

		List<PatchDefinition> planned = RoutePlanner.plan(patches, startX, startY);
		int plannedSplit = -1;
		BankStop plannedBank = null;
		if (supplyPlanner.requiresBankStop(types, states, planned))
		{
			List<PatchDefinition> splitRoute = RoutePlanner.plan(patches, startX, startY, true);
			int candidate = firstHarvestIndex(splitRoute);
			if (candidate > 0 && candidate < splitRoute.size())
			{
				BankStop candidateBank = bankStopFor(splitRoute, candidate);
				if (candidateBank != null)
				{
					planned = splitRoute;
					plannedSplit = candidate;
					plannedBank = candidateBank;
				}
			}
		}

		route = Collections.unmodifiableList(planned);
		splitIndex = plannedSplit;
		bankStop = plannedBank;
		bankDone = plannedSplit < 0;
		bankStopPending = false;
		index = 0;
		active = true;
		atStop = false;
		routeReady = false;
		beginStop();
		message("Route started: " + route.size() + " stops.");
		if (isSplitRun())
		{
			message("Inventory limit reached. Run split in 2 parts; bank stop at "
				+ bankStopName() + ".");
		}
		message("Withdraw the bank tab supplies, then close the bank.");

		int plane = player != null && player.getWorldLocation() != null
			? player.getWorldLocation().getPlane() : 0;
		WorldPoint legStart = new WorldPoint(startX, startY, plane);
		shortestPath.clearResults();
		shortestPath.applyTeleportMode(true);
		queryStops(0, legStart);
	}

	private void queryStops(int from, WorldPoint legStart)
	{
		List<PatchDefinition> current = route;
		for (int i = from; i < current.size(); i++)
		{
			// Only the active stop needs its precise standing tile. The remaining legs are
			// supply-planning hints and can use the static patch coordinate without scanning
			// the scene for every stop.
			WorldPoint target = i == index ? navigationPoint(current.get(i)) : point(current.get(i));
			shortestPath.querySupply(i, legStart, target);
			legStart = target;
		}
	}

	private static int firstHarvestIndex(List<PatchDefinition> route)
	{
		for (int i = 0; i < route.size(); i++)
		{
			if (RoutePlanner.isHarvestType(route.get(i).getType()))
			{
				return i;
			}
		}
		return -1;
	}

	private static BankStop bankStopFor(List<PatchDefinition> route, int split)
	{
		PatchDefinition next = route.get(split);
		BankStop bank = BankLocations.byName(next.getBank());
		if (bank == null && split > 0)
		{
			bank = BankLocations.byName(route.get(split - 1).getBank());
		}
		if (bank == null)
		{
			bank = BankLocations.nearest(next.getX(), next.getY(), next.getPlane());
		}
		return bank;
	}

	private void stopOnClientThread(boolean announce)
	{
		boolean wasActive = active;
		active = false;
		preparing = false;
		routeReady = false;
		atStop = false;
		guide = null;
		stopNavigationPoint = null;
		currentTasks = Collections.emptyList();
		route = Collections.emptyList();
		index = 0;
		splitIndex = -1;
		bankStop = null;
		bankStopPending = false;
		bankDone = false;
		compostedPatches.clear();
		paidPatches.clear();
		shortestPath.clearResults();
		clearPath();
		if (announce && wasActive)
		{
			message("Run stopped.");
		}
	}

	private void finish()
	{
		active = false;
		preparing = false;
		routeReady = false;
		atStop = false;
		guide = null;
		stopNavigationPoint = null;
		currentTasks = Collections.emptyList();
		route = Collections.emptyList();
		index = 0;
		splitIndex = -1;
		bankStop = null;
		bankStopPending = false;
		bankDone = false;
		compostedPatches.clear();
		paidPatches.clear();
		shortestPath.clearResults();
		clearPath();
		message("Run complete.");
	}

	private static WorldPoint point(PatchDefinition patch)
	{
		return new WorldPoint(patch.getX(), patch.getY(), patch.getPlane());
	}

	private void sendCurrentTarget()
	{
		sendCurrentTarget(true);
	}

	private void sendCurrentTarget(boolean announce)
	{
		List<PatchDefinition> current = route;
		int currentIndex = index;
		if (currentIndex >= current.size())
		{
			return;
		}
		PatchDefinition target = current.get(currentIndex);
		WorldPoint point = currentNavigationPoint();
		if (point == null)
		{
			return;
		}
		Map<String, Object> data = new HashMap<>();
		data.put("target", point);
		eventBus.post(new PluginMessage("shortestpath", "path", data));
		lastTarget = point;
		if (announce)
		{
			message("Next: " + target.getDisplayName() + " (" + (currentIndex + 1) + "/"
				+ current.size() + ")");
		}
	}

	private void clearPath()
	{
		if (lastTarget != null)
		{
			eventBus.post(new PluginMessage("shortestpath", "clear"));
			lastTarget = null;
		}
	}

	private void message(String text)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", PREFIX + text, null);
	}

	private static int distance(int x1, int y1, int x2, int y2)
	{
		return Math.max(Math.abs(x1 - x2), Math.abs(y1 - y2));
	}
}
