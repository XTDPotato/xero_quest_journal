package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.runtime.QuestLocation;

/** Client-only links to optional fullscreen map screens. */
final class OptionalMapBridge {
    private record Request(Screen source, String map, QuestLocation target) {}
    private static Request pending;
    private static Screen xaeroToCenter;
    private static QuestLocation xaeroTarget;
    private static String journeySignature = "";

    private OptionalMapBridge() {}

    static boolean hasSupportedMap() {
        return hasMap("xaeroworldmap") || hasMap("journeymap");
    }

    static boolean hasMap(String id) {
        return ModList.get().isLoaded(id);
    }

    static void openAfterClose(Screen closingScreen, String map, QuestLocation target) {
        pending = new Request(closingScreen, map, target);
    }

    static void refreshWaypoints() {
        if (ModList.get().isLoaded("xaeroworldmap") || ModList.get().isLoaded("xaerominimap"))
            XaeroWaypointBridge.refresh();
        if (ModList.get().isLoaded("journeymap")) refreshJourneyMap();
    }

    static void tick() {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.level == null) {
            pending = null;
            xaeroToCenter = null;
            xaeroTarget = null;
            journeySignature = "";
            return;
        }
        if (ModList.get().isLoaded("journeymap")) {
            String signature = game.level.dimension().location() + "|" + ClientQuestDefinitions.revision() + "|" + ClientQuestProgress.revision()
                    + "|" + String.join(",", ClientQuestProgress.trackedIds());
            if (!signature.equals(journeySignature)) {
                journeySignature = signature;
                refreshJourneyMap();
            }
        }
        if (pending == null) return;
        if (game.screen == pending.source()) return;
        Request request = pending;
        pending = null;
        String map = request.map() == null ? (hasMap("xaeroworldmap") ? "xaeroworldmap" : "journeymap") : request.map();
        try {
            if (map.equals("xaeroworldmap")) openXaero(game, request.target());
            else openJourneyMap(game, request.target());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Unable to open optional map {}", map, failure);
            if (request.map() == null && map.equals("xaeroworldmap") && hasMap("journeymap")) {
                pending = new Request(request.source(), "journeymap", request.target());
            } else {
                game.gui.setOverlayMessage(AdventureProfileScreen.text("map_failed"), false);
            }
        }
    }

    private static ResourceKey<Level> dimension(Minecraft game, QuestLocation target) {
        var id = ResourceLocation.tryParse(target.dimension());
        return id == null ? game.level.dimension() : ResourceKey.create(Registries.DIMENSION, id);
    }

    private static void openXaero(Minecraft game, QuestLocation target) throws ReflectiveOperationException {
        Class<?> sessionType = Class.forName("xaero.map.WorldMapSession");
        Object session = sessionType.getMethod("getCurrentSession").invoke(null);
        if (session == null) throw new IllegalStateException("Xaero world map session is not available");
        Object processor = sessionType.getMethod("getMapProcessor").invoke(session);
        Class<?> processorType = processor.getClass();
        var map = (Screen) Class.forName("xaero.map.gui.GuiMap")
                .getConstructor(Screen.class, Screen.class, processorType, Entity.class)
                .newInstance(game.screen, game.screen, processor, game.player);
        game.setScreen(map);
        if (target == null) return;
        Object world = processorType.getMethod("getMapWorld").invoke(processor);
        var dimension = dimension(game, target);
        Object current = world.getClass().getMethod("getCurrentDimensionId").invoke(world);
        if (!dimension.equals(current)) {
            world.getClass().getMethod("setCustomDimensionId", ResourceKey.class).invoke(world, dimension);
            processorType.getMethod("checkForWorldUpdate").invoke(processor);
        }
        xaeroToCenter = map;
        xaeroTarget = target;
    }

    static void afterMapRender(Screen screen) {
        if (xaeroToCenter != screen) return;
        QuestLocation target = xaeroTarget;
        xaeroToCenter = null;
        xaeroTarget = null;
        try {
            // The map initializes its camera on its first render, then accepts a block destination.
            var cameraDestination = screen.getClass().getDeclaredField("cameraDestination");
            cameraDestination.setAccessible(true);
            cameraDestination.set(screen, new int[] {(int) Math.floor(target.x()), (int) Math.floor(target.z())});
        } catch (ReflectiveOperationException | RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not center Xaero world map on quest coordinates", failure);
        }
    }

    private static void openJourneyMap(Minecraft game, QuestLocation target) throws ReflectiveOperationException {
        Class<?> managerType = Class.forName("journeymap.client.ui.UIManager");
        Object manager = managerType.getField("INSTANCE").get(null);
        Object map = managerType.getMethod("getOrOpenFullscreenMap").invoke(manager);
        if (map == null) throw new IllegalStateException("JourneyMap fullscreen map is not available");
        if (target == null) return;
        var dimension = dimension(game, target);
        Class<?> mode = Class.forName("journeymap.api.v2.client.display.Context$MapType");
        map.getClass().getMethod("updateMapType", mode, Integer.class, ResourceKey.class)
                .invoke(map, mode.getField("Day").get(null), null, dimension);
        map.getClass().getMethod("centerOn", double.class, double.class).invoke(map, target.x(), target.z());
    }

    private static void refreshJourneyMap() {
        try {
            Class<?> bridge = Class.forName("xtdpotato.xero_quest_journal.client.JourneyMapWaypointBridge");
            bridge.getDeclaredMethod("refresh").invoke(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            XeroQuestJournal.LOGGER.debug("JourneyMap waypoint bridge unavailable", failure);
        }
    }
}
