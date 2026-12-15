package com.romte.braindeadfarmrun;

import com.google.inject.Provides;
import com.romte.braindeadfarmrun.bank.BankSupplyLine;
import com.romte.braindeadfarmrun.bank.BankTab;
import com.romte.braindeadfarmrun.bank.SupplyPlanner;
import com.romte.braindeadfarmrun.runtime.PatchTracker;
import com.romte.braindeadfarmrun.runtime.RunSession;
import com.romte.braindeadfarmrun.runtime.ShortestPathService;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

@PluginDescriptor(
	name = "Braindead Farm Run",
	description = "Plans allotment, herb, tree, fruit tree, calquat, hardwood and seaweed runs: what to bring, where to go and when to return",
	tags = {"farming", "farm run", "herb run", "tree run", "fruit tree", "allotment", "calquat", "hardwood", "seaweed", "timers", "planner"}
)
public class BraindeadFarmRunPlugin extends Plugin
{
	@Inject
	private BraindeadFarmRunConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private PatchTracker patchTracker;

	@Inject
	private RunSession runSession;

	@Inject
	private ShortestPathService shortestPathService;

	@Inject
	private BankTab bankTab;

	@Inject
	private SupplyPlanner supplyPlanner;

	@Inject
	private EventBus eventBus;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private FarmRunInfoOverlay infoOverlay;

	@Inject
	private InventoryWearOverlay inventoryWearOverlay;

	@Inject
	private InventoryActionOverlay inventoryActionOverlay;

	@Inject
	private FarmRunWorldOverlay worldOverlay;

	@Inject
	private FarmRunMinimapOverlay minimapOverlay;

	@Inject
	private FarmRunDialogOverlay dialogOverlay;

	private NavigationButton navButton;
	private BraindeadFarmRunPanel panel;
	private int panelTicks;
	private int questTicks;
	private boolean bankRefreshQueued;
	private boolean bankLayoutDirty;
	private boolean wasActive;
	private int lastResultVersion = -1;

	@Override
	protected void startUp()
	{
		patchTracker.startUp();
		eventBus.register(patchTracker);
		eventBus.register(shortestPathService);
		eventBus.register(runSession);

		bankTab.startUp(() ->
		{
			if (!runSession.allResultsReady())
			{
				return null;
			}
			List<BankSupplyLine> plan = supplyPlanner.plan(runSession.selectedTypes(),
				patchTracker.snapshot(), runSession.planStops(), runSession.planTeleportLines(),
				runSession.planRequiredItems(), runSession.planCharterCoins(),
				runSession.planTotalTiles());
			return runSession.isSecondPart() ? supplyPlanner.remainingOnly(plan) : plan;
		}, supplyPlanner::runePouchSignature);
		bankTab.setEnabled(true);
		overlayManager.add(infoOverlay);
		overlayManager.add(inventoryWearOverlay);
		overlayManager.add(inventoryActionOverlay);
		overlayManager.add(worldOverlay);
		overlayManager.add(minimapOverlay);
		overlayManager.add(dialogOverlay);
		clientThread.invokeLater(supplyPlanner::refreshQuestState);

		panel = new BraindeadFarmRunPanel(runSession, config, configManager,
			bankTab::isBankKnown, bankTab::isBankOpen, shortestPathService::isInstalled);
		navButton = NavigationButton.builder()
			.tooltip("Braindead Farm Run")
			.icon(ImageUtil.loadImageResource(BraindeadFarmRunPlugin.class, "icon.png"))
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
	}

	@Override
	protected void shutDown()
	{
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		eventBus.unregister(patchTracker);
		patchTracker.shutDown();
		eventBus.unregister(shortestPathService);
		eventBus.unregister(runSession);
		runSession.stop();
		overlayManager.remove(infoOverlay);
		overlayManager.remove(inventoryWearOverlay);
		overlayManager.remove(inventoryActionOverlay);
		overlayManager.remove(worldOverlay);
		overlayManager.remove(minimapOverlay);
		dialogOverlay.restore();
		overlayManager.remove(dialogOverlay);
		bankTab.shutDown();
		panel = null;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (questTicks++ % 100 == 0)
		{
			supplyPlanner.refreshQuestState();
		}
		boolean active = runSession.isActive();
		if (active != wasActive)
		{
			if (active)
			{
				lastResultVersion = -1;
			}
			wasActive = active;
			bankTab.setRunActive(active);
		}
		if (active && runSession.allResultsReady() && !bankTab.hasPlan()
			&& bankTab.isBankOpen())
		{
			// Results can arrive before setRunActive(true) is processed. Retry here so a
			// fast stop/start cannot leave the panel stuck on CREATING ROUTE.
			bankTab.invalidatePlan();
			bankTab.refresh();
		}
		if (active && runSession.allResultsReady() && bankTab.hasPlan())
		{
			runSession.setPreparing(false);
			bankTab.unlockButton();
		}
		bankTab.onGameTick();
		if (bankLayoutDirty)
		{
			bankLayoutDirty = false;
			bankTab.refresh();
		}
		if (panel != null && ++panelTicks % 5 == 0)
		{
			panel.refresh();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		int id = event.getContainerId();
		if (id == InventoryID.BANK || id == InventoryID.INV || id == InventoryID.WORN)
		{
			bankLayoutDirty = true;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.LOGIN_SCREEN
			|| state == GameState.LOGIN_SCREEN_AUTHENTICATOR
			|| state == GameState.CONNECTION_LOST
			|| state == GameState.HOPPING)
		{
			runSession.stopForLogout();
		}
		if (state == GameState.LOGGED_IN || state == GameState.LOGIN_SCREEN)
		{
			bankTab.resetBankKnown();
		}
		if (state == GameState.LOGGED_IN)
		{
			questTicks = 0;
			clientThread.invokeLater(supplyPlanner::refreshQuestState);
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarbitId() == VarbitID.SPELLBOOK)
		{
			runSession.refreshTeleportPreference();
		}
		if (event.getVarbitId() == VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE)
		{
			clientThread.invokeLater(() ->
			{
				supplyPlanner.refreshQuestState();
				bankTab.invalidatePlan();
				if (bankTab.isBankOpen())
				{
					bankTab.refresh();
				}
			});
		}
		if (SupplyPlanner.isRunePouchVarbit(event.getVarbitId()))
		{
			bankTab.invalidatePlan();
			if (bankTab.isBankOpen())
			{
				bankTab.refresh();
			}
		}
	}

	@Subscribe
	public void onPluginMessage(PluginMessage event)
	{
		if (!"shortestpath".equals(event.getNamespace()) || !"result".equals(event.getName())
			|| bankRefreshQueued)
		{
			return;
		}
		// Wait for the whole route's results, then rebuild the bank plan once. Refreshing on
		// every result would recompute and relayout the tab repeatedly while the bank is open.
		bankRefreshQueued = true;
		clientThread.invokeLater(() ->
		{
			bankRefreshQueued = false;
			int version = shortestPathService.resultVersion();
			if (version == lastResultVersion)
			{
				return;
			}
			lastResultVersion = version;
			if (runSession.allResultsReady())
			{
				// Build the supply plan once, only after the whole route is known.
				// Invalidate even while the bank is closed so a later bank open does not
				// reuse a plan built from an older Shortest Path result.
				bankTab.invalidatePlan();
				if (bankTab.isBankOpen())
				{
					bankTab.refresh();
				}
			}
		});
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		bankTab.onWidgetLoaded(event);
		if (runSession.isBankStopPending())
		{
			// The second bank visit shows only the remaining part of the route.
			bankTab.invalidatePlan();
			bankTab.refresh();
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		bankTab.onWidgetClosed(event);
		if (event.getGroupId() == InterfaceID.BANKMAIN)
		{
			if (runSession.isBankStopPending())
			{
				runSession.resumeAfterBank();
			}
			else
			{
				// The player has had a chance to withdraw the tab's supplies; recompute the
				// leg with the inventory they are actually leaving with.
				bankTab.invalidatePlan();
				runSession.refreshRouteForInventory();
			}
		}
	}

	@Subscribe
	public void onScriptCallbackEvent(ScriptCallbackEvent event)
	{
		bankTab.onScriptCallbackEvent(event);
	}

	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		bankTab.onScriptPreFired(event);
	}

	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		bankTab.onScriptPostFired(event);
	}

	@Subscribe(priority = -1.0f)
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		bankTab.onMenuOptionClicked(event);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!BraindeadFarmRunConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		boolean bottomlessChanged = "bottomlessCompostBucket".equals(event.getKey());
		if (bottomlessChanged || isSeedKey(event.getKey()) || isProtectionKey(event.getKey()))
		{
			bankTab.invalidatePlan();
			// ConfigChanged is posted on the caller thread; panel changes originate on AWT.
			clientThread.invokeLater(() ->
			{
				if (bankTab.isBankOpen())
				{
					bankTab.refresh();
				}
			});
			if (bottomlessChanged && panel != null)
			{
				panel.setBottomless(config.bottomlessCompostBucket());
			}
		}
	}

	private static boolean isSeedKey(String key)
	{
		return BraindeadFarmRunConfig.HERB_SEED_KEY.equals(key)
			|| BraindeadFarmRunConfig.TREE_SEED_KEY.equals(key)
			|| BraindeadFarmRunConfig.FRUIT_TREE_SEED_KEY.equals(key)
			|| BraindeadFarmRunConfig.ALLOTMENT_SEED_KEY.equals(key)
			|| BraindeadFarmRunConfig.HARDWOOD_SEED_KEY.equals(key);
	}

	private static boolean isProtectionKey(String key)
	{
		return BraindeadFarmRunConfig.PAY_TREES_KEY.equals(key)
			|| BraindeadFarmRunConfig.PAY_FRUIT_TREES_KEY.equals(key)
			|| BraindeadFarmRunConfig.PAY_HARDWOOD_KEY.equals(key);
	}

	@Provides
	BraindeadFarmRunConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(BraindeadFarmRunConfig.class);
	}

}
