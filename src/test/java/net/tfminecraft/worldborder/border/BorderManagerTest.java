package net.tfminecraft.worldborder.border;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import net.tfminecraft.worldborder.WorldBorder;
import net.tfminecraft.worldborder.cache.Cache;

@SuppressWarnings("deprecation")
class BorderManagerTest {

    private final int savedInterval = Cache.tickIntervalTicks;
    private final double savedDamage = Cache.damage;
    private final int savedInset = Cache.graceInset;
    private final String savedTitle = Cache.titleWarning;
    private final String savedSubtitle = Cache.subtitleWarning;
    private final List<String> savedWorlds = Cache.worlds;
    private final Map<String, Region> savedBorders = Cache.borders;

    private final AtomicReference<Runnable> scheduledTick = new AtomicReference<>();
    private final List<Player> onlinePlayers = new ArrayList<>();
    private MockedStatic<Bukkit> bukkit;
    private WorldBorder plugin;
    private BukkitScheduler scheduler;
    private BukkitTask task;
    private BorderManager manager;
    private World world;

    @BeforeEach
    void setUp() {
        Cache.tickIntervalTicks = 20;
        Cache.damage = 3.5;
        Cache.graceInset = 10;
        Cache.titleWarning = "Border warning";
        Cache.subtitleWarning = "Return to safety";
        Cache.worlds = new ArrayList<>();
        Cache.borders = new LinkedHashMap<>();
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100));

        bukkit = mockStatic(Bukkit.class);
        scheduler = mock(BukkitScheduler.class);
        task = mock(BukkitTask.class);
        plugin = mock(WorldBorder.class);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(ignored -> onlinePlayers);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(invocation -> {
                    scheduledTick.set(invocation.getArgument(1));
                    return task;
                });
        world = mock(World.class);
        when(world.getName()).thenReturn("overworld");
        manager = new BorderManager(plugin);
        manager.start();
    }

    @AfterEach
    void tearDown() {
        if (manager != null) {
            manager.stop();
        }
        if (bukkit != null) {
            bukkit.close();
        }
        Cache.tickIntervalTicks = savedInterval;
        Cache.damage = savedDamage;
        Cache.graceInset = savedInset;
        Cache.titleWarning = savedTitle;
        Cache.subtitleWarning = savedSubtitle;
        Cache.worlds = savedWorlds;
        Cache.borders = savedBorders;
    }

    @Test
    void startUsesConfiguredIntervalAndRestartCancelsPreviousTask() {
        verify(scheduler).runTaskTimer(eq(plugin), any(Runnable.class), eq(20L), eq(5L));
        verify(plugin.getLogger()).info("Border tick started (interval=20 ticks).");
        assertNotNull(scheduledTick.get());

        BukkitTask previousTask = task;
        task = mock(BukkitTask.class);
        Cache.tickIntervalTicks = 25;
        manager.start();

        verify(previousTask).cancel();
        verify(scheduler).runTaskTimer(eq(plugin), any(Runnable.class), eq(25L), eq(5L));
        manager.stop();
        manager.stop();
        verify(task, times(1)).cancel();
        verify(previousTask, times(1)).cancel();
    }

    @ParameterizedTest
    @EnumSource(value = GameMode.class, names = {"SURVIVAL", "ADVENTURE"})
    void warningDoesNotOverwriteTitles(GameMode mode) {
        Player player = playerAt(5, 50);
        when(player.getGameMode()).thenReturn(mode);

        tick();
        tick();
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
        verify(player, never()).resetTitle();
        verify(player, never()).damage(anyDouble());

        move(player, 50, 50);
        tick();
        tick();
        verify(player, never()).resetTitle();
        verify(player, never()).damage(anyDouble());
    }

    @ParameterizedTest
    @EnumSource(value = GameMode.class, names = {"SURVIVAL", "ADVENTURE"})
    void outsideClearsWarningAndAppliesOnlyPositiveDamage(GameMode mode) {
        Player player = playerAt(5, 50);
        when(player.getGameMode()).thenReturn(mode);
        tick();

        move(player, 101, 50);
        tick();
        verify(player, never()).resetTitle();
        verify(player, never()).damage(anyDouble());
        advanceSecond(5);
        verify(player).damage(0.875);

        Cache.damage = 0;
        advanceSecond(1);
        Cache.damage = -2;
        advanceSecond(1);
        verify(player, times(1)).damage(anyDouble());
        verify(player, never()).resetTitle();
    }

    @ParameterizedTest
    @EnumSource(value = GameMode.class, names = {"CREATIVE", "SPECTATOR"})
    void exemptModesClearAnExistingWarningAndPreventDamage(GameMode mode) {
        Player player = playerAt(5, 50);
        tick();
        when(player.getGameMode()).thenReturn(mode);
        move(player, -1, 50);

        tick();
        advanceSecond(6);
        verify(player, never()).resetTitle();
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
        verify(player, never()).damage(anyDouble());
    }

    @Test
    void bypassPermissionClearsAnExistingWarningAndPreventsDamage() {
        Player player = playerAt(5, 50);
        tick();
        when(player.hasPermission("worldborder.bypass")).thenReturn(true);
        move(player, 101, 50);

        tick();
        advanceSecond(6);
        verify(player, never()).resetTitle();
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
        verify(player, never()).damage(anyDouble());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingOrFilteredWorldClearsWarningAndPreventsDamage(boolean filterWorld) {
        Player player = playerAt(5, 50);
        tick();
        if (filterWorld) {
            Cache.worlds.add("another-world");
        } else {
            Cache.borders.clear();
        }
        move(player, 101, 50);

        tick();
        advanceSecond(6);
        verify(player, never()).resetTitle();
        verify(player, never()).damage(anyDouble());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offlineWarningsArePrunedBeforeThePlayerReturns(boolean missingPlayer) {
        Player player = playerAt(5, 50);
        tick();
        onlinePlayers.clear();
        if (missingPlayer) {
            bukkit.when(() -> Bukkit.getPlayer(player.getUniqueId())).thenReturn(null);
        } else {
            when(player.isOnline()).thenReturn(false);
        }
        tick();

        onlinePlayers.add(player);
        when(player.isOnline()).thenReturn(true);
        bukkit.when(() -> Bukkit.getPlayer(player.getUniqueId())).thenReturn(player);
        move(player, 50, 50);
        tick();
        verify(player, never()).resetTitle();
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void stoppingClearsWarningsBeforeTheNextStart() {
        Player player = playerAt(5, 50);
        tick();
        manager.stop();
        manager.start();
        move(player, 50, 50);

        tick();
        verify(player, never()).resetTitle();
        verify(player, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void fatalBorderDamageEndsTheJourneyEvenOnImmediateRespawn() {
        Player p = playerAt(-10, 50);
        doAnswer(invocation -> {
            when(p.isDead()).thenReturn(true);
            return null;
        }).when(p).damage(anyDouble());
        tick();
        advanceSecond(5);
        when(p.isDead()).thenReturn(false);
        advanceSecond(2);
        verify(p).damage(Cache.damage / 4);
    }

    @Test
    void deadPlayersAreSkippedWithoutBorderChecksOrDamage() {
        Player dead = mock(Player.class);
        when(dead.isDead()).thenReturn(true);
        onlinePlayers.add(dead);
        Player alive = playerAt(101, 50);

        tick();
        verify(dead, never()).getGameMode();
        verify(dead, never()).getWorld();
        verify(dead, never()).getLocation();
        verify(dead, never()).sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
        verify(dead, never()).resetTitle();
        verify(dead, never()).damage(anyDouble());
        advanceSecond(5);
        verify(alive).damage(0.875);
    }

    @Test
    void lethalBandKillsOutrightAndClearsTheWarning() {
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100, 50, 500));
        Player player = playerAt(5, 50);
        tick();

        move(player, 120, 50);
        tick();
        verify(player, never()).damage(anyDouble());
        advanceSecond(5);
        verify(player).damage(0.875);
        verify(player, never()).setHealth(anyDouble());

        doAnswer(invocation -> {
            when(player.isDead()).thenReturn(true);
            return null;
        }).when(player).setHealth(0);
        move(player, 150, 50);
        tick();
        verify(player).setHealth(0);
        verify(player, times(1)).damage(anyDouble());
        verify(player, never()).resetTitle();
        verify(player, never()).teleport(any(Location.class));
    }

    @Test
    void cancelledDeathInTheLethalBandMovesThePlayerToTheWorldSpawn() {
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100, 50, 500));
        Location spawn = new Location(world, 50, 64, 50);
        when(world.getSpawnLocation()).thenReturn(spawn);
        Player player = playerAt(150, 50);
        when(player.getName()).thenReturn("Revived");
        when(player.teleport(spawn)).thenReturn(true);

        tick();

        verify(player).setHealth(0);
        verify(player).teleport(spawn);
        verify(plugin.getLogger()).info(
                "Moved Revived out of the lethal band to the spawn of overworld after their death was cancelled.");
    }

    @Test
    void failedMoveAfterACancelledDeathIsReportedNotClaimed() {
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100, 50, 500));
        when(world.getSpawnLocation()).thenReturn(new Location(world, 50, 64, 50));
        Player player = playerAt(150, 50);
        when(player.getName()).thenReturn("Stuck");

        tick();

        verify(plugin.getLogger()).warning("Could not move Stuck out of the lethal band after their death was cancelled.");
        verify(plugin.getLogger(), never()).info(contains("Moved Stuck"));
    }

    @Test
    void beyondTheBufferNothingHappensAndAnExistingWarningIsCleared() {
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100, 50, 500));
        Player player = playerAt(5, 50);
        tick();

        move(player, 50, 700);
        tick();
        tick();
        verify(player, never()).resetTitle();
        verify(player, never()).damage(anyDouble());
        verify(player, never()).setHealth(anyDouble());
    }

    @Test
    void exemptPlayersAreNeverKilledInTheLethalBand() {
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100, 0, 500));
        Player bypass = playerAt(200, 50);
        when(bypass.hasPermission("worldborder.bypass")).thenReturn(true);
        Player creative = playerAt(200, 50);
        when(creative.getGameMode()).thenReturn(GameMode.CREATIVE);

        tick();
        verify(bypass, never()).setHealth(anyDouble());
        verify(creative, never()).setHealth(anyDouble());
    }

    @Test
    void approachNearCrossReturnAndMessageFailure() {
        var messages = mock(net.tfminecraft.tlibs.feedback.PluginMessages.class);
        manager.stop();
        manager = new BorderManager(plugin, messages, true);
        manager.start();
        Player p = playerAt(40, 50);
        tick();
        move(p, 8, 50);
        tick();
        verify(messages).send(p, "approach", net.tfminecraft.tlibs.feedback.MessageType.WARNING);
        verify(messages).send(p, "near", net.tfminecraft.tlibs.feedback.MessageType.INFO);
        move(p, -10, 50);
        tick();
        org.mockito.Mockito.doThrow(new IllegalStateException()).when(messages)
                .send(p, "safe", net.tfminecraft.tlibs.feedback.MessageType.DANGER);
        move(p, 1, 50);
        tick();
        verify(messages).send(p, "safe", net.tfminecraft.tlibs.feedback.MessageType.DANGER);
        var boat = mock(org.bukkit.entity.Boat.class);
        when(boat.getUniqueId()).thenReturn(UUID.randomUUID());
        when(p.getVehicle()).thenReturn(boat);
        tick();
        tick();
        verify(p, never()).damage(anyDouble());
    }

    @Test
    void brokenVehicleLookupFallsBackWithoutDisablingEnforcement() {
        manager.stop();
        manager = new BorderManager(plugin, null, true);
        manager.start();
        Player p = playerAt(20, 50);
        try (var bridge = mockStatic(VehicleInset.class)) {
            bridge.when(() -> VehicleInset.resolve(p)).thenThrow(new NoClassDefFoundError());
            tick();
            bridge.verify(() -> VehicleInset.resolve(p));
        }
        move(p, -10, 50);
        tick();
        advanceSecond(5);
        verify(p).damage(Cache.damage / 4);
    }

    @Test
    void virtualAircraftSeatIsCachedUntilDismountWithoutBukkitVehicle() {
        Cache.borders.put("overworld", new Region("overworld", 0, 1000, 0, 1000));
        var messages = mock(net.tfminecraft.tlibs.feedback.PluginMessages.class);
        manager.stop();
        manager = new BorderManager(plugin, messages, true);
        manager.start();
        Player p = playerAt(150, 500);
        var seated = new java.util.concurrent.atomic.AtomicBoolean(true);
        var ride = new VehicleInset(128, (player, all) -> seated.get() && player == p && all);
        try (var bridge = mockStatic(VehicleInset.class)) {
            bridge.when(() -> VehicleInset.resolve(p)).thenReturn(ride).thenReturn(null);
            tick();
            move(p, 127, 500);
            advanceSecond(2);
            verify(messages).send(p, "approach", net.tfminecraft.tlibs.feedback.MessageType.WARNING);
            bridge.verify(() -> VehicleInset.resolve(p));
            seated.set(false);
            tick();
            tick();
            bridge.verify(() -> VehicleInset.resolve(p), times(2));
        }
    }

    @Test
    void offlineTimeDoesNotRenewGraceOrIncreaseDamage() {
        Player p = playerAt(-10, 50);
        tick();
        advanceSecond(5);
        verify(p).damage(Cache.damage / 4);
        onlinePlayers.clear();
        when(p.isOnline()).thenReturn(false);
        advanceSecond(30);
        onlinePlayers.add(p);
        when(p.isOnline()).thenReturn(true);
        advanceSecond(2);
        verify(p, times(2)).damage(Cache.damage / 4);
    }

    @Test
    void reloadingTheRegionDoesNotRenewGrace() {
        Player p = playerAt(-10, 50);
        tick();
        advanceSecond(5);
        Cache.borders.put("overworld", new Region("overworld", 0, 100, 0, 100));
        manager.start();
        advanceSecond(1);
        verify(p, times(2)).damage(Cache.damage / 4);
    }

    @Test
    void retreatAlongShorterCornerAxisStillCounts() {
        Player p = playerAt(-11, -50);
        tick();
        advanceSecond(4);
        move(p, 0, -50);
        advanceSecond(1);
        verify(p, never()).damage(anyDouble());
    }

    @Test
    void distantPlayersUseSlowScan() {
        Cache.borders.put("overworld", new Region("overworld", 0, 1000, 0, 1000));
        Player p = playerAt(500, 500);
        advanceSecond(1);
        verify(p, times(1)).getLocation();
        move(p, 120, 500);
        advanceSecond(1);
        verify(p, times(5)).getLocation();
    }

    private Player playerAt(double x, double z) {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.isOnline()).thenReturn(true);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getWorld()).thenReturn(world);
        move(player, x, z);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        onlinePlayers.add(player);
        return player;
    }

    private void move(Player player, double x, double z) {
        when(player.getLocation()).thenReturn(new Location(world, x, 64, z));
    }

    private void advanceSecond(int seconds) {
        for (int i = 0; i < seconds * 4; i++) tick();
    }

    private void tick() {
        scheduledTick.get().run();
    }
}
