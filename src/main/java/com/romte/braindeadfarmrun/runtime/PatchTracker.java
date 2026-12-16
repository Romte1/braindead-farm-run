package com.romte.braindeadfarmrun.runtime;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.romte.braindeadfarmrun.BraindeadFarmRunConfig;
import com.romte.braindeadfarmrun.data.PatchLocator;
import com.romte.braindeadfarmrun.data.Patches;
import com.romte.braindeadfarmrun.domain.patch.Crop;
import com.romte.braindeadfarmrun.domain.patch.GrowthClock;
import com.romte.braindeadfarmrun.domain.patch.PatchDefinition;
import com.romte.braindeadfarmrun.domain.patch.PatchState;
import com.romte.braindeadfarmrun.domain.patch.PatchStateMapper;
import com.romte.braindeadfarmrun.domain.patch.PatchStates;
import com.romte.braindeadfarmrun.domain.patch.PatchType;
import java.awt.Rectangle;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;

/**
 * Tracks farming patches from the objects that spawn in the scene and their varbits.
 *
 * <p>All client state is touched on the client thread. The panel reads a concurrent snapshot.</p>
 */
@Singleton
public class PatchTracker
{
	private static final String STATE_KEY = "patchStates";
	private static final String TIME_TRACKING_GROUP = "timetracking";
	private static final String FARM_TICK_OFFSET = "farmTickOffset";
	private static final String FARM_TICK_OFFSET_PRECISION = "farmTickOffsetPrecision";

	private final Client client;
	private final ClientThread clientThread;
	private final ConfigManager configManager;
	private final Gson gson;
	private final BraindeadFarmRunConfig config;
	private final Map<String, PatchState> states = new ConcurrentHashMap<>();
	private final Map<String, Long> observedAt = new ConcurrentHashMap<>();
	private final Map<GameObject, TrackedObject> tracked = new HashMap<>();
	private final Map<String, Rectangle> patchAreas = new HashMap<>();
	private final Set<String> patchAreaMisses = new HashSet<>();
	private final Map<String, TileObject> cropTargets = new HashMap<>();
	private final Set<String> cropTargetMisses = new HashSet<>();
	private final Map<String, TileObject> displayTargets = new HashMap<>();
	private final Set<String> displayTargetMisses = new HashSet<>();
	private final Set<NPC> farmers = new HashSet<>();
	private final Set<NPC> leprechauns = new HashSet<>();
	private final Set<Integer> farmingVarbits = new HashSet<>();
	private volatile boolean dirty;
	private volatile long stateVersion;

	@Inject
	PatchTracker(Client client, ClientThread clientThread, ConfigManager configManager, Gson gson,
		BraindeadFarmRunConfig config)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.configManager = configManager;
		this.gson = gson;
		this.config = config;
		for (PatchDefinition patch : Patches.all())
		{
			farmingVarbits.add(patch.getVarbit());
		}
	}

	public void startUp()
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				load();
				importTimeTracking();
				trackSceneNpcs();
			}
		});
	}

	public void shutDown()
	{
		save();
		states.clear();
		observedAt.clear();
		tracked.clear();
		patchAreas.clear();
		patchAreaMisses.clear();
		cropTargets.clear();
		cropTargetMisses.clear();
		displayTargets.clear();
		displayTargetMisses.clear();
		farmers.clear();
		leprechauns.clear();
		dirty = false;
	}

	/** Increases whenever a farming patch state changes. */
	public long stateVersion()
	{
		return stateVersion;
	}

	/** Immutable copy of the current patch states, safe to read from the Swing thread. */
	public Map<String, PatchState> snapshot()
	{
		return Collections.unmodifiableMap(new HashMap<>(states));
	}

	/** Current state of one patch without copying the whole map. */
	public PatchState stateFor(PatchDefinition patch)
	{
		return patch == null ? null : states.get(patch.getId());
	}

	/** Time Tracking stores whether the farmer is protecting this patch. */
	public boolean isProtected(PatchDefinition patch)
	{
		for (int region : patch.getRegions())
		{
			String key = region + "." + patch.getVarbit() + ".protected";
			if (Boolean.TRUE.equals(configManager.getRSProfileConfiguration("timetracking", key,
				Boolean.class)))
			{
				return true;
			}
		}
		return false;
	}

	/** Records that the player paid the farmer for this patch. */
	public void markPaid(PatchDefinition patch)
	{
		if (patch == null)
		{
			return;
		}
		PatchState state = states.get(patch.getId());
		if (state != null)
		{
			states.put(patch.getId(), state.withPaid(true));
			dirty = true;
			stateVersion++;
		}
	}

	/** Reads the live varbit for a patch, refreshing state that may have loaded before the scene. */
	public void refresh(PatchDefinition patch)
	{
		if (patch == null)
		{
			return;
		}
		int value = client.getVarbitValue(patch.getVarbit());
		PatchState previous = states.get(patch.getId());
		Instant now = Instant.now();
		PatchState next = PatchStateMapper.apply(patch.getId(),
			PatchStates.get().decode(patch.getType(), value), previous, now,
			timeTrackingTickOffset(patch.getType().getTickMinutes()));
		if (!next.equals(previous))
		{
			states.put(patch.getId(), next);
			observedAt.put(patch.getId(), now.toEpochMilli());
			cropTargets.remove(patch.getId());
			cropTargetMisses.remove(patch.getId());
			displayTargets.remove(patch.getId());
			displayTargetMisses.remove(patch.getId());
			dirty = true;
			stateVersion++;
		}
	}

	/**
	 * Bounds of the soil patch near the patch coordinate. The farming varbit object is often
	 * only a single crop model, so this scans the neighbouring tiles for the static patch
	 * objects (including ground decorations) and returns their combined footprint.
	 */
	public Rectangle patchAreaFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		Rectangle cached = patchAreas.get(patch.getId());
		if (cached != null)
		{
			return cached;
		}
		if (patchAreaMisses.contains(patch.getId()))
		{
			Player player = client.getLocalPlayer();
			if (player == null || player.getWorldLocation() == null
				|| distance(player.getWorldLocation().getX(), player.getWorldLocation().getY(),
					patch.getX(), patch.getY()) > 16)
			{
				return null;
			}
			// The first scan may have run before the scene finished loading. Retry once the
			// player is close enough for the patch objects to be present.
			patchAreaMisses.remove(patch.getId());
		}
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView == null || worldView.getScene() == null)
		{
			return null;
		}
		int plane = patch.getPlane();
		Tile[][][] tiles = worldView.getScene().getTiles();
		if (plane < 0 || plane >= tiles.length)
		{
			return null;
		}
		int baseX = worldView.getBaseX();
		int baseY = worldView.getBaseY();
		int centerX = patch.getX() - baseX;
		int centerY = patch.getY() - baseY;
		List<Rectangle> candidates = new ArrayList<>();
		for (int x = centerX - 8; x <= centerX + 8; x++)
		{
			for (int y = centerY - 8; y <= centerY + 8; y++)
			{
				if (x < 0 || y < 0 || x >= Constants.SCENE_SIZE || y >= Constants.SCENE_SIZE
					|| tiles[plane][x][y] == null)
				{
					continue;
				}
				Tile tile = tiles[plane][x][y];
				GameObject[] objects = tile.getGameObjects();
				if (objects != null)
				{
					for (GameObject object : objects)
					{
						addAreaCandidate(candidates, patch, object, baseX, baseY);
					}
				}
				addAreaCandidate(candidates, patch, tile.getGroundObject(), baseX, baseY);
				addAreaCandidate(candidates, patch, tile.getDecorativeObject(), baseX, baseY);
				addAreaCandidate(candidates, patch, tile.getWallObject(), baseX, baseY);
			}
		}
		if (candidates.isEmpty())
		{
			patchAreaMisses.add(patch.getId());
			return null;
		}
		Rectangle seed = null;
		int seedDistance = Integer.MAX_VALUE;
		for (Rectangle candidate : candidates)
		{
			int distance = rectangleDistance(candidate, patch.getX(), patch.getY());
			int area = candidate.width * candidate.height;
			if (seed == null || distance < seedDistance
				|| (distance == seedDistance && area > seed.width * seed.height))
			{
				seed = candidate;
				seedDistance = distance;
			}
		}
		Rectangle area = new Rectangle(seed);
		boolean changed;
		do
		{
			changed = false;
			for (Rectangle candidate : candidates)
			{
				if (!area.contains(candidate) && rectangleGap(area, candidate) <= 1)
				{
					area.add(candidate);
					changed = true;
				}
			}
		}
		while (changed);
		patchAreas.put(patch.getId(), area);
		return area;
	}

	private void addAreaCandidate(List<Rectangle> candidates, PatchDefinition patch,
		TileObject object, int baseX, int baseY)
	{
		if (object == null)
		{
			return;
		}
		ObjectComposition definition = client.getObjectDefinition(object.getId());
		if (definition == null || definition.getName() == null
			|| !isPatchArea(patch.getType(), definition.getName()))
		{
			return;
		}
		int minX;
		int minY;
		int maxX;
		int maxY;
		if (object instanceof GameObject)
		{
			GameObject gameObject = (GameObject) object;
			Point min = gameObject.getSceneMinLocation();
			Point max = gameObject.getSceneMaxLocation();
			minX = baseX + min.getX();
			minY = baseY + min.getY();
			maxX = baseX + max.getX();
			maxY = baseY + max.getY();
		}
		else
		{
			WorldPoint location = object.getWorldLocation();
			minX = location.getX();
			minY = location.getY();
			maxX = minX;
			maxY = minY;
		}
		candidates.add(new Rectangle(minX, minY, maxX - minX + 1, maxY - minY + 1));
	}

	private static int rectangleDistance(Rectangle rectangle, int x, int y)
	{
		int dx = x < rectangle.x ? rectangle.x - x
			: x >= rectangle.x + rectangle.width ? x - (rectangle.x + rectangle.width - 1) : 0;
		int dy = y < rectangle.y ? rectangle.y - y
			: y >= rectangle.y + rectangle.height ? y - (rectangle.y + rectangle.height - 1) : 0;
		return Math.max(dx, dy);
	}

	private static int rectangleGap(Rectangle a, Rectangle b)
	{
		int dx = a.x + a.width <= b.x ? b.x - (a.x + a.width)
			: b.x + b.width <= a.x ? a.x - (b.x + b.width) : 0;
		int dy = a.y + a.height <= b.y ? b.y - (a.y + a.height)
			: b.y + b.height <= a.y ? a.y - (b.y + b.height) : 0;
		return Math.max(dx, dy);
	}

	private GameObject trackedVarbitObjectFor(PatchDefinition patch, int compareX, int compareY)
	{
		GameObject best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (Map.Entry<GameObject, TrackedObject> entry : tracked.entrySet())
		{
			if (!entry.getValue().patch.getId().equals(patch.getId()))
			{
				continue;
			}
			GameObject object = entry.getKey();
			WorldPoint location = object.getWorldLocation();
			if (location == null || location.getPlane() != patch.getPlane())
			{
				continue;
			}
			int distance = distanceSquared(location.getX(), location.getY(), compareX, compareY);
			if (distance < bestDistance)
			{
				best = object;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static boolean isPatchArea(PatchType type, String name)
	{
		String lower = name.toLowerCase(Locale.ROOT);
		switch (type)
		{
			case ALLOTMENT:
				return lower.contains("allotment");
			case HERB:
				return lower.contains("herb") && lower.contains("patch");
			case TREE:
				return lower.contains("tree patch") && !lower.contains("fruit")
					&& !lower.contains("hardwood") && !lower.contains("calquat");
			case FRUIT_TREE:
				return lower.contains("fruit tree");
			case CALQUAT:
				return lower.contains("calquat");
			case HARDWOOD_TREE:
				return lower.contains("hardwood");
			case SEAWEED:
				return lower.contains("seaweed");
			default:
				return false;
		}
	}

	/**
	 * A walkable tile beside the patch that is closest to the tool leprechaun. Allotment,
	 * flower and herb produce is noted at the leprechaun, so this avoids sending the player to
	 * the far side of a large patch. Client thread only.
	 */
	public WorldPoint targetTileFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		NPC leprechaun = toolLeprechaunFor(patch);
		WorldPoint leprechaunPoint = leprechaun == null ? null : leprechaun.getWorldLocation();
		int compareX = leprechaunPoint == null ? patch.getX() : leprechaunPoint.getX();
		int compareY = leprechaunPoint == null ? patch.getY() : leprechaunPoint.getY();
		TileObject cropObject = displayObjectFor(patch);
		Rectangle area = cropObject == null ? patchAreaFor(patch) : null;
		List<WorldPoint> cropTiles = new ArrayList<>();
		WorldPoint patchTile = null;
		int bestDistance = Integer.MAX_VALUE;
		if (cropObject instanceof GameObject)
		{
			GameObject gameObject = (GameObject) cropObject;
			Point min = gameObject.getSceneMinLocation();
			Point max = gameObject.getSceneMaxLocation();
			WorldView worldView = client.getTopLevelWorldView();
			if (worldView != null)
			{
				for (int x = min.getX(); x <= max.getX(); x++)
				{
					for (int y = min.getY(); y <= max.getY(); y++)
					{
						WorldPoint point = new WorldPoint(worldView.getBaseX() + x,
							worldView.getBaseY() + y, patch.getPlane());
						cropTiles.add(point);
						int distance = distanceSquared(point.getX(), point.getY(), compareX,
							compareY);
						if (distance < bestDistance)
						{
							bestDistance = distance;
							patchTile = point;
						}
					}
				}
			}
		}
		else if (cropObject != null)
		{
			WorldPoint point = cropObject.getWorldLocation();
			if (point != null && point.getPlane() == patch.getPlane())
			{
				cropTiles.add(point);
				patchTile = point;
				bestDistance = distanceSquared(point.getX(), point.getY(), compareX, compareY);
			}
		}
		if (patchTile == null)
		{
			cropTiles = cropTilesFor(patch);
			for (WorldPoint cropTile : cropTiles)
			{
				int distance = distanceSquared(cropTile.getX(), cropTile.getY(), compareX,
					compareY);
				if (distance < bestDistance)
				{
					bestDistance = distance;
					patchTile = cropTile;
				}
			}
		}
		if (patchTile == null && area != null && (area.width > 1 || area.height > 1))
		{
			for (int x = area.x; x < area.x + area.width; x++)
			{
				for (int y = area.y; y < area.y + area.height; y++)
				{
					int distance = distanceSquared(x, y, compareX, compareY);
					if (distance < bestDistance)
					{
						bestDistance = distance;
						patchTile = new WorldPoint(x, y, patch.getPlane());
					}
				}
			}
		}
		if (patchTile == null)
		{
			GameObject object = trackedVarbitObjectFor(patch, compareX, compareY);
			patchTile = object == null
				? new WorldPoint(patch.getX(), patch.getY(), patch.getPlane())
				: object.getWorldLocation();
		}
		List<WorldPoint> blockedTiles = cropTiles;
		if (cropObject != null)
		{
			List<WorldPoint> allCropTiles = cropTilesFor(patch);
			if (!allCropTiles.isEmpty())
			{
				blockedTiles = allCropTiles;
			}
		}
		WorldPoint target = adjacentWalkable(patchTile, area, blockedTiles, compareX, compareY,
			leprechaunPoint);
		return target;
	}

	/**
	 * A patch tile is not where the player stands. Find a walkable neighbour of the selected
	 * patch tile, outside the crop footprint, closest to the tool leprechaun.
	 */
	private WorldPoint adjacentWalkable(WorldPoint patchTile, Rectangle area,
		List<WorldPoint> cropTiles, int compareX, int compareY, WorldPoint leprechaunPoint)
	{
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView == null)
		{
			return patchTile;
		}
		int plane = patchTile.getPlane();
		CollisionData[] collisionMaps = worldView.getCollisionMaps();
		int[][] flags = collisionMaps != null && plane >= 0 && plane < collisionMaps.length
			&& collisionMaps[plane] != null ? collisionMaps[plane].getFlags() : null;
		int baseX = worldView.getBaseX();
		int baseY = worldView.getBaseY();
		int[][] directions = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
		WorldPoint best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (int[] direction : directions)
		{
			int worldX = patchTile.getX() + direction[0];
			int worldY = patchTile.getY() + direction[1];
			if (leprechaunPoint != null && worldX == leprechaunPoint.getX()
				&& worldY == leprechaunPoint.getY())
			{
				continue;
			}
			if (area != null && worldX >= area.x && worldX < area.x + area.width
				&& worldY >= area.y && worldY < area.y + area.height)
			{
				continue;
			}
			boolean crop = false;
			for (WorldPoint tile : cropTiles)
			{
				if (tile.getX() == worldX && tile.getY() == worldY)
				{
					crop = true;
					break;
				}
			}
			if (crop)
			{
				continue;
			}
			int sceneX = worldX - baseX;
			int sceneY = worldY - baseY;
			if (sceneX < 0 || sceneY < 0 || sceneX >= Constants.SCENE_SIZE
				|| sceneY >= Constants.SCENE_SIZE)
			{
				continue;
			}
			if (flags != null && (flags[sceneX][sceneY] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) != 0)
			{
				continue;
			}
			int distance = distanceSquared(worldX, worldY, compareX, compareY);
			if (distance < bestDistance)
			{
				bestDistance = distance;
				best = new WorldPoint(worldX, worldY, plane);
			}
		}
		return best == null ? patchTile : best;
	}

	/**
	 * Object the guide should outline: the crop if it can be identified, otherwise the tracked
	 * farming object for the patch, whichever is closest to the leprechaun/player.
	 */
	public TileObject displayObjectFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		TileObject cached = displayTargets.get(patch.getId());
		if (cached != null)
		{
			return cached;
		}
		if (displayTargetMisses.contains(patch.getId()))
		{
			Player player = client.getLocalPlayer();
			if (player == null || player.getWorldLocation() == null
				|| distance(player.getWorldLocation().getX(), player.getWorldLocation().getY(),
					patch.getX(), patch.getY()) > 16)
			{
				return null;
			}
			displayTargetMisses.remove(patch.getId());
		}
		TileObject crop = cropObjectFor(patch);
		if (crop != null)
		{
			displayTargets.put(patch.getId(), crop);
			return crop;
		}
		NPC leprechaun = toolLeprechaunFor(patch);
		WorldPoint leprechaunPoint = leprechaun == null ? null : leprechaun.getWorldLocation();
		Player player = client.getLocalPlayer();
		WorldPoint playerPoint = player == null ? null : player.getWorldLocation();
		int compareX = leprechaunPoint != null ? leprechaunPoint.getX()
			: playerPoint != null ? playerPoint.getX() : patch.getX();
		int compareY = leprechaunPoint != null ? leprechaunPoint.getY()
			: playerPoint != null ? playerPoint.getY() : patch.getY();
		GameObject tracked = trackedVarbitObjectFor(patch, compareX, compareY);
		if (tracked == null)
		{
			displayTargetMisses.add(patch.getId());
		}
		else
		{
			displayTargets.put(patch.getId(), tracked);
		}
		return tracked;
	}

	/**
	 * The actual crop object nearest the player/leprechaun. This is what the world overlay
	 * outlines and what the action icon is drawn on.
	 */
	public TileObject cropObjectFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		TileObject cached = cropTargets.get(patch.getId());
		if (cached != null)
		{
			return cached;
		}
		if (cropTargetMisses.contains(patch.getId()))
		{
			Player player = client.getLocalPlayer();
			if (player == null || player.getWorldLocation() == null
				|| distance(player.getWorldLocation().getX(), player.getWorldLocation().getY(),
					patch.getX(), patch.getY()) > 16)
			{
				return null;
			}
			cropTargetMisses.remove(patch.getId());
		}
		PatchState state = states.get(patch.getId());
		Crop crop = state == null ? null : state.getCrop();
		if (crop == null)
		{
			// An empty patch has no crop. The tracked varbit object is the patch itself.
			return null;
		}
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView == null || worldView.getScene() == null)
		{
			return null;
		}
		String token = crop.name().toLowerCase(Locale.ROOT).replace('_', ' ');
		int plane = patch.getPlane();
		Tile[][][] tiles = worldView.getScene().getTiles();
		if (plane < 0 || plane >= tiles.length)
		{
			return null;
		}
		int baseX = worldView.getBaseX();
		int baseY = worldView.getBaseY();
		int centerX = patch.getX() - baseX;
		int centerY = patch.getY() - baseY;
		List<TileObject> candidates = new ArrayList<>();
		for (int x = centerX - 7; x <= centerX + 7; x++)
		{
			for (int y = centerY - 7; y <= centerY + 7; y++)
			{
				if (x < 0 || y < 0 || x >= Constants.SCENE_SIZE || y >= Constants.SCENE_SIZE
					|| tiles[plane][x][y] == null)
				{
					continue;
				}
				Tile tile = tiles[plane][x][y];
				GameObject[] objects = tile.getGameObjects();
				if (objects != null)
				{
					for (GameObject object : objects)
					{
						addCropCandidate(candidates, object, token, plane,
							patch.getX(), patch.getY(), patch.getVarbit());
					}
				}
				addCropCandidate(candidates, tile.getGroundObject(), token, plane,
					patch.getX(), patch.getY(), patch.getVarbit());
				addCropCandidate(candidates, tile.getDecorativeObject(), token, plane,
					patch.getX(), patch.getY(), patch.getVarbit());
				addCropCandidate(candidates, tile.getWallObject(), token, plane,
					patch.getX(), patch.getY(), patch.getVarbit());
			}
		}
		if (candidates.isEmpty())
		{
			cropTargetMisses.add(patch.getId());
			return null;
		}
		List<WorldPoint> cluster = cropTilesFor(patch);
		if (!cluster.isEmpty())
		{
			List<TileObject> inCluster = new ArrayList<>();
			for (TileObject candidate : candidates)
			{
				if (objectNearCluster(candidate, cluster))
				{
					inCluster.add(candidate);
				}
			}
			if (!inCluster.isEmpty())
			{
				candidates = inCluster;
			}
		}
		NPC leprechaun = toolLeprechaunFor(patch);
		WorldPoint leprechaunPoint = leprechaun == null ? null : leprechaun.getWorldLocation();
		Player player = client.getLocalPlayer();
		WorldPoint playerPoint = player == null ? null : player.getWorldLocation();
		int compareX = leprechaunPoint != null ? leprechaunPoint.getX()
			: playerPoint != null ? playerPoint.getX() : patch.getX();
		int compareY = leprechaunPoint != null ? leprechaunPoint.getY()
			: playerPoint != null ? playerPoint.getY() : patch.getY();
		TileObject best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (TileObject candidate : candidates)
		{
			WorldPoint location = candidate.getWorldLocation();
			if (location == null)
			{
				continue;
			}
			int objectDistance = distanceSquared(location.getX(), location.getY(),
				compareX, compareY);
			if (objectDistance < bestDistance)
			{
				bestDistance = objectDistance;
				best = candidate;
			}
		}
		if (best == null)
		{
			cropTargetMisses.add(patch.getId());
		}
		else
		{
			cropTargets.put(patch.getId(), best);
		}
		return best;
	}

	private void addCropCandidate(List<TileObject> candidates, TileObject object, String token,
		int plane, int patchX, int patchY, int varbit)
	{
		if (object == null)
		{
			return;
		}
		ObjectComposition definition = client.getObjectDefinition(object.getId());
		if (definition == null || definition.getName() == null
			|| definition.getVarbitId() != varbit
			|| !definition.getName().toLowerCase(Locale.ROOT).contains(token))
		{
			return;
		}
		WorldPoint location = object.getWorldLocation();
		if (location == null || location.getPlane() != plane
			|| distance(location.getX(), location.getY(), patchX, patchY) > 6)
		{
			return;
		}
		candidates.add(object);
	}

	private static boolean objectNearCluster(TileObject object, List<WorldPoint> cluster)
	{
		WorldPoint location = object.getWorldLocation();
		if (location == null)
		{
			return false;
		}
		for (WorldPoint point : cluster)
		{
			if (distance(location.getX(), location.getY(), point.getX(), point.getY()) <= 1)
			{
				return true;
			}
		}
		return false;
	}

	private List<WorldPoint> cropTilesFor(PatchDefinition patch)
	{
		PatchState state = states.get(patch.getId());
		Crop crop = state == null ? null : state.getCrop();
		if (crop == null)
		{
			return Collections.emptyList();
		}
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView == null || worldView.getScene() == null)
		{
			return Collections.emptyList();
		}
		String token = crop.name().toLowerCase(Locale.ROOT).replace('_', ' ');
		int plane = patch.getPlane();
		Tile[][][] tiles = worldView.getScene().getTiles();
		if (plane < 0 || plane >= tiles.length)
		{
			return Collections.emptyList();
		}
		int centerX = patch.getX() - worldView.getBaseX();
		int centerY = patch.getY() - worldView.getBaseY();
		List<WorldPoint> found = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		for (int x = centerX - 6; x <= centerX + 6; x++)
		{
			for (int y = centerY - 6; y <= centerY + 6; y++)
			{
				if (x < 0 || y < 0 || x >= Constants.SCENE_SIZE || y >= Constants.SCENE_SIZE
					|| tiles[plane][x][y] == null)
				{
					continue;
				}
				Tile tile = tiles[plane][x][y];
				GameObject[] objects = tile.getGameObjects();
				if (objects != null)
				{
					for (GameObject object : objects)
					{
						addCropTiles(found, seen, object, token, worldView, patch.getVarbit());
					}
				}
				addCropTiles(found, seen, tile.getGroundObject(), token, worldView,
					patch.getVarbit());
				addCropTiles(found, seen, tile.getDecorativeObject(), token, worldView,
					patch.getVarbit());
				addCropTiles(found, seen, tile.getWallObject(), token, worldView,
					patch.getVarbit());
			}
		}
		if (found.isEmpty())
		{
			return found;
		}
		WorldPoint seed = null;
		int seedDistance = Integer.MAX_VALUE;
		for (WorldPoint point : found)
		{
			int distance = distance(point.getX(), point.getY(), patch.getX(), patch.getY());
			if (distance < seedDistance)
			{
				seed = point;
				seedDistance = distance;
			}
		}
		List<WorldPoint> cluster = new ArrayList<>();
		for (WorldPoint point : found)
		{
			if (distance(point.getX(), point.getY(), seed.getX(), seed.getY()) <= 3)
			{
				cluster.add(point);
			}
		}
		return cluster;
	}

	private void addCropTiles(List<WorldPoint> found, Set<Long> seen, TileObject object,
		String cropToken, WorldView worldView, int varbit)
	{
		if (object == null)
		{
			return;
		}
		ObjectComposition definition = client.getObjectDefinition(object.getId());
		if (definition == null || definition.getName() == null
			|| definition.getVarbitId() != varbit
			|| !definition.getName().toLowerCase(Locale.ROOT).contains(cropToken))
		{
			return;
		}
		if (object instanceof GameObject)
		{
			GameObject gameObject = (GameObject) object;
			Point min = gameObject.getSceneMinLocation();
			Point max = gameObject.getSceneMaxLocation();
			for (int x = min.getX(); x <= max.getX(); x++)
			{
				for (int y = min.getY(); y <= max.getY(); y++)
				{
					addCropTile(found, seen, worldView.getBaseX() + x, worldView.getBaseY() + y,
						object.getPlane());
				}
			}
		}
		else
		{
			WorldPoint location = object.getWorldLocation();
			addCropTile(found, seen, location.getX(), location.getY(), location.getPlane());
		}
	}

	private static void addCropTile(List<WorldPoint> found, Set<Long> seen, int x, int y,
		int plane)
	{
		long key = ((long) plane << 32) ^ ((long) (x & 0xffff) << 16) ^ (y & 0xffff);
		if (seen.add(key))
		{
			found.add(new WorldPoint(x, y, plane));
		}
	}

	/** Nearest tool leprechaun loaded for a patch. Client thread only. */
	public NPC toolLeprechaunFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		NPC best = nearestLeprechaun(leprechauns, patch);
		if (best != null)
		{
			return best;
		}
		WorldView worldView = client.getTopLevelWorldView();
		return worldView == null || worldView.npcs() == null
			? null : nearestLeprechaun(worldView.npcs(), patch);
	}

	private static NPC nearestLeprechaun(Iterable<? extends NPC> candidates, PatchDefinition patch)
	{
		NPC best = null;
		int bestDistance = 24;
		for (NPC npc : candidates)
		{
			if (!isToolLeprechaun(npc))
			{
				continue;
			}
			WorldPoint location = npc.getWorldLocation();
			if (location == null || location.getPlane() != patch.getPlane())
			{
				continue;
			}
			int distance = distance(location.getX(), location.getY(), patch.getX(), patch.getY());
			if (distance < bestDistance)
			{
				best = npc;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Nearest loaded farmer or gardener for a patch. Client thread only. */
	public NPC farmerFor(PatchDefinition patch)
	{
		if (patch == null)
		{
			return null;
		}
		NPC best = nearestFarmer(farmers, patch);
		if (best != null)
		{
			return best;
		}

		// The NPC may have loaded before this plugin subscribed, or the spawn event may have
		// been missed during a region change. Fall back to the current world view once.
		WorldView worldView = client.getTopLevelWorldView();
		return worldView == null || worldView.npcs() == null
			? null : nearestFarmer(worldView.npcs(), patch);
	}

	private static NPC nearestFarmer(Iterable<? extends NPC> candidates, PatchDefinition patch)
	{
		NPC best = null;
		int bestDistance = 21;
		for (NPC npc : candidates)
		{
			if (!isFarmer(npc))
			{
				continue;
			}
			WorldPoint location = npc.getWorldLocation();
			if (location == null || location.getPlane() != patch.getPlane())
			{
				continue;
			}
			int distance = distance(location.getX(), location.getY(), patch.getX(), patch.getY());
			if (distance < bestDistance)
			{
				best = npc;
				bestDistance = distance;
			}
		}
		return best;
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		trackNpc(event.getNpc());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		farmers.remove(event.getNpc());
		leprechauns.remove(event.getNpc());
	}

	private void trackSceneNpcs()
	{
		WorldView worldView = client.getTopLevelWorldView();
		if (worldView != null && worldView.npcs() != null)
		{
			for (NPC npc : worldView.npcs())
			{
				trackNpc(npc);
			}
		}
	}

	private void trackNpc(NPC npc)
	{
		if (isFarmer(npc))
		{
			farmers.add(npc);
		}
		if (isToolLeprechaun(npc))
		{
			leprechauns.add(npc);
		}
	}

	private static boolean isToolLeprechaun(NPC npc)
	{
		if (npc == null)
		{
			return false;
		}
		String name = npc.getName();
		if (name == null)
		{
			NPCComposition composition = npc.getComposition();
			name = composition == null ? null : composition.getName();
		}
		return name != null && name.toLowerCase(Locale.ROOT).contains("tool leprechaun");
	}

	private static boolean isFarmer(NPC npc)
	{
		if (npc == null)
		{
			return false;
		}
		// Patch gardeners have unique names (for example Heskel or Alain), so the reliable
		// property is the "Pay" action. Do not match names containing "farmer": that also
		// picks up Master Farmers, which only have Pickpocket.
		NPCComposition composition = npc.getComposition();
		if (composition == null || composition.getActions() == null)
		{
			return false;
		}
		for (String action : composition.getActions())
		{
			if (action != null && action.startsWith("Pay"))
			{
				return true;
			}
		}
		return false;
	}

	private static int distance(int x1, int y1, int x2, int y2)
	{
		return Math.max(Math.abs(x1 - x2), Math.abs(y1 - y2));
	}

	private static int distanceSquared(int x1, int y1, int x2, int y2)
	{
		int dx = x1 - x2;
		int dy = y1 - y2;
		return dx * dx + dy * dy;
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		GameObject object = event.getGameObject();
		ObjectComposition definition = client.getObjectDefinition(object.getId());
		if (definition == null)
		{
			return;
		}
		int varbit = definition.getVarbitId();
		if (varbit <= 0 || !farmingVarbits.contains(varbit))
		{
			return;
		}
		WorldPoint location = object.getWorldLocation();
		if (location == null)
		{
			return;
		}
		PatchDefinition patch = PatchLocator.find(location.getRegionID(), varbit,
			location.getX(), location.getY());
		if (patch == null)
		{
			return;
		}
		tracked.put(object, new TrackedObject(patch, varbit));
		update(patch, client.getVarbitValue(varbit), Instant.now());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		GameObject object = event.getGameObject();
		tracked.remove(object);
		cropTargets.values().removeIf(cached -> cached == object);
		displayTargets.values().removeIf(cached -> cached == object);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		int varbit = event.getVarbitId();
		if (!farmingVarbits.contains(varbit))
		{
			return;
		}
		int value = client.getVarbitValue(varbit);
		Instant now = Instant.now();
		for (TrackedObject object : tracked.values())
		{
			if (object.varbit == varbit)
			{
				update(object.patch, value, now);
			}
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGGED_IN:
				load();
				importTimeTracking();
				trackSceneNpcs();
				break;
			case LOGIN_SCREEN:
				save();
				tracked.clear();
				patchAreas.clear();
				patchAreaMisses.clear();
				cropTargets.clear();
				cropTargetMisses.clear();
				displayTargets.clear();
				displayTargetMisses.clear();
				farmers.clear();
				leprechauns.clear();
				states.clear();
				observedAt.clear();
				stateVersion++;
				break;
			case LOADING:
				tracked.clear();
				patchAreas.clear();
				patchAreaMisses.clear();
				cropTargets.clear();
				cropTargetMisses.clear();
				displayTargets.clear();
				displayTargetMisses.clear();
				farmers.clear();
				leprechauns.clear();
				stateVersion++;
				break;
			default:
				break;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (dirty)
		{
			dirty = false;
			save();
		}
	}

	private void update(PatchDefinition patch, int value, Instant now)
	{
		PatchState previous = states.get(patch.getId());
		PatchState next = PatchStateMapper.apply(patch.getId(),
			PatchStates.get().decode(patch.getType(), value), previous, now,
			timeTrackingTickOffset(patch.getType().getTickMinutes()));
		states.put(patch.getId(), next);
		observedAt.put(patch.getId(), now.toEpochMilli());
		cropTargets.remove(patch.getId());
		cropTargetMisses.remove(patch.getId());
		displayTargets.remove(patch.getId());
		displayTargetMisses.remove(patch.getId());
		dirty = true;
		stateVersion++;
	}

	private void load()
	{
		if (configManager.getRSProfileKey() == null)
		{
			return;
		}
		String json = configManager.getRSProfileConfiguration(BraindeadFarmRunConfig.GROUP, STATE_KEY);
		if (json == null || json.isEmpty())
		{
			return;
		}
		JsonObject stored = gson.fromJson(json, JsonObject.class);
		if (stored == null)
		{
			return;
		}
		boolean hadStates = !states.isEmpty();
		states.clear();
		observedAt.clear();
		boolean loaded = false;
		for (Map.Entry<String, JsonElement> entry : stored.entrySet())
		{
			StoredPatch value = gson.fromJson(entry.getValue(), StoredPatch.class);
			if (value == null)
			{
				continue;
			}
			PatchState state = value.toState(entry.getKey(), tickOffsetForCrop(value.crop));
			if (state != null)
			{
				states.put(entry.getKey(), state);
				if (value.observedAt > 0)
				{
					observedAt.put(entry.getKey(), value.observedAt);
				}
				loaded = true;
			}
		}
		if (loaded || hadStates)
		{
			stateVersion++;
		}
	}

	private int tickOffsetForCrop(String cropName)
	{
		if (cropName == null)
		{
			return 0;
		}
		try
		{
			return timeTrackingTickOffset(Crop.valueOf(cropName).getType().getTickMinutes());
		}
		catch (IllegalArgumentException ex)
		{
			return 0;
		}
	}

	/**
	 * Mirrors Time Tracking's farm tick offset selection. The offset is only trusted when its
	 * precision covers the patch's tick length or is at least 40 minutes.
	 */
	private int timeTrackingTickOffset(int tickMinutes)
	{
		if (configManager.getRSProfileKey() == null)
		{
			return 0;
		}
		Integer offset = timeTrackingInt(FARM_TICK_OFFSET);
		Integer precision = timeTrackingInt(FARM_TICK_OFFSET_PRECISION);
		if (offset == null || precision == null
			|| (precision < tickMinutes && precision < 40))
		{
			return 0;
		}
		return offset;
	}

	private Integer timeTrackingInt(String key)
	{
		String raw = configManager.getRSProfileConfiguration(TIME_TRACKING_GROUP, key);
		if (raw == null || raw.isEmpty())
		{
			return null;
		}
		try
		{
			return Integer.parseInt(raw);
		}
		catch (NumberFormatException ex)
		{
			return null;
		}
	}

	/**
	 * Reads the timers RuneLite's Time Tracking plugin already saved. Each patch is stored as
	 * {@code regionId.varbitId = "value:unixSeconds"}; the timestamp is when the varbit changed,
	 * which lets us estimate the planting time without visiting the patch.
	 */
	private void importTimeTracking()
	{
		if (!config.importTimeTracking() || configManager.getRSProfileKey() == null)
		{
			return;
		}
		boolean changed = false;
		for (PatchDefinition patch : Patches.all())
		{
			String raw = configManager.getRSProfileConfiguration(TIME_TRACKING_GROUP,
				patch.getRegionId() + "." + patch.getVarbit());
			if (raw == null)
			{
				continue;
			}
			String[] parts = raw.split(":");
			if (parts.length < 2)
			{
				continue;
			}
			int value;
			long changedAtSeconds;
			try
			{
				value = Integer.parseInt(parts[0]);
				changedAtSeconds = Long.parseLong(parts[1]);
			}
			catch (NumberFormatException e)
			{
				continue;
			}
			long changedAtMillis = changedAtSeconds * 1000L;
			Instant changedAt = Instant.ofEpochMilli(changedAtMillis);
			long lastObserved = observedAt.getOrDefault(patch.getId(), 0L);
			if (lastObserved >= changedAtMillis - 60_000L)
			{
				continue; // our live data is newer
			}
			PatchState previous = states.get(patch.getId());
			PatchStates.Decoded decoded = PatchStates.get().decode(patch.getType(), value);
			if (decoded.getState() == PatchStates.State.UNKNOWN)
			{
				continue;
			}
			if (decoded.getState() == PatchStates.State.EMPTY)
			{
				// Value 0 for a tree patch is already the first weedy stage. Record it even when
				// there is no earlier crop, otherwise a patch that was never visited by this
				// plugin loses its weeds and the bank tab omits the rake.
				states.put(patch.getId(), PatchState.empty(patch.getId())
					.withWeeds(decoded.getStage() > 0));
			}
			else
			{
				states.put(patch.getId(), PatchStateMapper.applyAt(patch.getId(), decoded,
					previous, changedAt,
					timeTrackingTickOffset(patch.getType().getTickMinutes())));
			}
			observedAt.put(patch.getId(), changedAtMillis);
			changed = true;
		}
		if (changed)
		{
			stateVersion++;
			save();
		}
	}

	private void save()
	{
		if (configManager.getRSProfileKey() == null)
		{
			return;
		}
		Map<String, StoredPatch> stored = new HashMap<>();
		for (Map.Entry<String, PatchState> entry : states.entrySet())
		{
			stored.put(entry.getKey(), StoredPatch.from(entry.getValue(),
				observedAt.getOrDefault(entry.getKey(), 0L)));
		}
		configManager.setRSProfileConfiguration(BraindeadFarmRunConfig.GROUP, STATE_KEY,
			gson.toJson(stored));
	}

	private static final class TrackedObject
	{
		private final PatchDefinition patch;
		private final int varbit;

		private TrackedObject(PatchDefinition patch, int varbit)
		{
			this.patch = patch;
			this.varbit = varbit;
		}
	}

	private static final class StoredPatch
	{
		private String crop;
		private long plantedAt;
		private boolean paid;
		private boolean diseased;
		private boolean dead;
		private boolean stump;
		private boolean checkHealth;
		private boolean fell;
		private boolean weedy;
		private long observedAt;

		private static StoredPatch from(PatchState state, long observedAt)
		{
			StoredPatch stored = new StoredPatch();
			stored.crop = state.getCrop() == null ? null : state.getCrop().name();
			stored.plantedAt = state.getPlantedAt() == null ? 0 : state.getPlantedAt().toEpochMilli();
			stored.paid = state.isPaid();
			stored.diseased = state.isDiseased();
			stored.dead = state.isDead();
			stored.stump = state.isStump();
			stored.checkHealth = state.isCheckHealth();
			stored.fell = state.isFell();
			stored.weedy = state.isWeedy();
			stored.observedAt = observedAt;
			return stored;
		}

		private PatchState toState(String patchId, int tickOffsetMinutes)
		{
			if (crop == null || plantedAt <= 0)
			{
				return PatchState.empty(patchId).withWeeds(weedy);
			}
			Crop value;
			try
			{
				value = Crop.valueOf(crop);
			}
			catch (IllegalArgumentException e)
			{
				return PatchState.empty(patchId);
			}
			Instant aligned = GrowthClock.alignToTick(value, Instant.ofEpochMilli(plantedAt),
				tickOffsetMinutes);
			return PatchState.planted(patchId, value, aligned, paid)
				.withDiseased(diseased)
				.withDead(dead)
				.withStump(stump)
				.withCheckHealth(checkHealth)
				.withFell(fell)
				.withWeeds(weedy);
		}
	}
}
