/*
 * WorldEdit, a Minecraft world manipulation toolkit
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldEdit team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.sk89q.worldedit.fabric;

import com.fastasyncworldedit.core.Fawe;
import com.fastasyncworldedit.core.configuration.Settings;
import com.fastasyncworldedit.fabric.FaweFabric;
import com.mojang.brigadier.CommandDispatcher;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.command.util.PermissionCondition;
import com.sk89q.worldedit.event.platform.ConfigurationLoadEvent;
import com.sk89q.worldedit.event.platform.PlatformReadyEvent;
import com.sk89q.worldedit.event.platform.PlatformUnreadyEvent;
import com.sk89q.worldedit.event.platform.PlatformsRegisteredEvent;
import com.sk89q.worldedit.event.platform.SessionIdleEvent;
import com.sk89q.worldedit.fabric.net.SelViewPayload;
import com.sk89q.worldedit.fabric.net.handler.WECUIPacketHandler;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.extension.platform.Platform;
import com.sk89q.worldedit.extension.platform.PlatformManager;
import com.sk89q.worldedit.internal.anvil.ChunkDeleter;
import com.sk89q.worldedit.internal.event.InteractionDebouncer;
import com.sk89q.worldedit.internal.util.LogManagerCompat;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.util.lifecycle.Lifecycled;
import com.sk89q.worldedit.util.lifecycle.SimpleLifecycled;
import com.sk89q.worldedit.util.formatting.WorldEditText;
import com.sk89q.worldedit.util.formatting.text.TranslatableComponent;
import com.sk89q.worldedit.world.biome.BiomeCategory;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.block.BlockCategory;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldedit.world.entity.EntityType;
import com.sk89q.worldedit.world.gamemode.GameModes;
import com.sk89q.worldedit.world.generation.ConfiguredFeatureType;
import com.sk89q.worldedit.world.generation.StructureType;
import com.sk89q.worldedit.world.item.ItemCategory;
import com.sk89q.worldedit.world.item.ItemType;
import com.sk89q.worldedit.world.weather.WeatherTypes;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.BlockHitResult;
import org.apache.logging.log4j.Logger;
import org.enginehub.piston.Command;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.google.common.base.Preconditions.checkNotNull;
import static com.sk89q.worldedit.fabric.FabricAdapter.adaptPlayer;
import static com.sk89q.worldedit.internal.anvil.ChunkDeleter.DELCHUNKS_FILE_NAME;

/**
 * The Fabric implementation of WorldEdit.
 */
public class FabricWorldEdit implements ModInitializer {

    private static final Logger LOGGER = LogManagerCompat.getLogger();
    public static final String MOD_ID = "fawe";

    public static final Lifecycled<MinecraftServer> LIFECYCLED_SERVER;

    static {
        SimpleLifecycled<MinecraftServer> lifecycledServer = SimpleLifecycled.invalid();
        ServerLifecycleEvents.SERVER_STARTED.register(lifecycledServer::newValue);
        ServerLifecycleEvents.SERVER_STOPPING.register(__ -> lifecycledServer.invalidate());
        LIFECYCLED_SERVER = lifecycledServer;
    }

    /**
     * {@return current server's registry access} Not for long-term storage.
     */
    public static RegistryAccess registryAccess() {
        return LIFECYCLED_SERVER.valueOrThrow().registryAccess();
    }

    /**
     * {@return current server's registry} Not for long-term storage.
     *
     * @param key the registry key
     */
    public static <T> Registry<T> getRegistry(ResourceKey<Registry<T>> key) {
        return LIFECYCLED_SERVER.valueOrThrow().registryAccess().lookupOrThrow(key);
    }

    private FabricPermissionsProvider provider;

    public static FabricWorldEdit inst;

    private InteractionDebouncer debouncer;
    private FabricPlatform platform;
    private FabricConfiguration config;
    private Path workingDir;

    private ModContainer container;

    public FabricWorldEdit() {
        inst = this;
    }

    @Override
    public void onInitialize() {
        WECUIPacketHandler.init();
        PayloadTypeRegistry.clientboundPlay().register(SelViewPayload.TYPE, SelViewPayload.CODEC);

        this.container = FabricLoader.getInstance().getModContainer(MOD_ID).orElseThrow(
            () -> new IllegalStateException("FAWE Fabric mod missing in Fabric")
        );

        // Setup working directory
        workingDir = FabricLoader.getInstance().getConfigDir().resolve("worldedit");
        if (!Files.exists(workingDir)) {
            try {
                Files.createDirectory(workingDir);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        this.platform = new FabricPlatform(this);
        debouncer = new InteractionDebouncer(platform);

        WorldEdit.getInstance().getPlatformManager().register(platform);

        config = new FabricConfiguration(this);
        this.provider = getInitialPermissionsProvider();

        ServerTickEvents.END_SERVER_TICK.register(ThreadSafeCache.getInstance());
        ServerTickEvents.END_SERVER_TICK.register(server -> ChunkPackets.flushBiomeResends());
        CommandRegistrationCallback.EVENT.register(this::registerCommands);
        ServerLifecycleEvents.SERVER_STARTING.register(this::onStartingServer);
        ServerLifecycleEvents.SERVER_STARTED.register(this::onStartServer);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::onStopServer);
        ServerPlayConnectionEvents.DISCONNECT.register(this::onPlayerDisconnect);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                this.onPlayerJoin(handler.player, server));
        AttackBlockCallback.EVENT.register(this::onLeftClickBlock);
        UseBlockCallback.EVENT.register(this::onRightClickBlock);
        UseItemCallback.EVENT.register(this::onRightClickItem);
        LOGGER.info("WorldEdit for Fabric (version " + getInternalVersion() + ") is loaded");


        // Sodium 0.9.x 的 NVIDIA 驱动规避（GL_DEBUG_OUTPUT_SYNCHRONOUS + 线程化优化禁用）
        // 会把 263 mods 的启动 GL 调用全部串行化——本实例实测启动挂起数分钟。
        // 通过反射清空其 workaround 集合（Sodium 无配置开关；该集合 entrypoint 阶段填充后不再变化）。
        try {
            Class<?> workarounds = Class.forName(
                "net.caffeinemc.mods.sodium.client.compatibility.workarounds.Workarounds");
            java.lang.reflect.Field field = workarounds.getDeclaredField("ACTIVE_WORKAROUNDS");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.concurrent.atomic.AtomicReference<java.util.Set<?>> ref =
                (java.util.concurrent.atomic.AtomicReference<java.util.Set<?>>) field.get(null);
            // Sodium 的集合是 unmodifiable 包装（clear() 会抛）；改为原子替换整个引用值。
            // 时机：本入口点运行时 Sodium 的 init 已填充完毕（23:09 会话实证：非空），
            // 替换后不会被重新填充——GL 上下文创建（所有 entrypoint 之后）读到空集。
            ref.set(java.util.Collections.emptySet());
            LOGGER.info("Sodium driver workarounds cleared (GL sync workaround disabled)");
        } catch (ClassNotFoundException ignored) {
            // Sodium 未安装——无需处理
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Failed to clear Sodium workarounds", e);
        }
        // 注意：不要在此处（平台注册前）触发 Settings/TranslationManager 等需要
        // CONFIGURATION capability 的调用——懒引用会缓存 NoCapablePlatformException，
        // 导致整个会话翻译/配置永久失效（表现为消息回退英文）。
    }

    private void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext registryAccess, Commands.CommandSelection environment) {
        WorldEdit.getInstance().getEventBus().post(new PlatformsRegisteredEvent());
        PlatformManager manager = WorldEdit.getInstance().getPlatformManager();
        Platform commandsPlatform = manager.queryCapability(Capability.USER_COMMANDS);
        if (commandsPlatform != platform || !platform.isHookingEvents()) {
            // We're not in control of commands/events -- do not register.
            return;
        }

        List<Command> commands = manager.getPlatformCommandManager().getCommandManager()
            .getAllCommands().toList();
        for (Command command : commands) {
            CommandWrapper.register(dispatcher, command);
            Set<String> perms = command.getCondition().as(PermissionCondition.class)
                .map(PermissionCondition::getPermissions)
                .orElseGet(Collections::emptySet);
            if (!perms.isEmpty()) {
                perms.forEach(getPermissionsProvider()::registerPermission);
            }
        }

        // Per-player edit visibility mode: sync applies with immediate client updates,
        // async batches them into full chunk re-sends at flush (freeze-update style).
        dispatcher.register(Commands.literal("fawemode")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .then(Commands.literal("sync").executes(ctx -> {
                java.util.UUID uuid = ctx.getSource().getPlayerOrException().getUUID();
                EditModeRegistry.setAsync(uuid, false);
                ctx.getSource().sendSuccess(
                    () -> net.minecraft.network.chat.Component.literal("FAWE edit mode: sync (immediate block updates)"), true);
                return 1;
            }))
            .then(Commands.literal("async").executes(ctx -> {
                java.util.UUID uuid = ctx.getSource().getPlayerOrException().getUUID();
                EditModeRegistry.setAsync(uuid, true);
                ctx.getSource().sendSuccess(
                    () -> net.minecraft.network.chat.Component.literal("FAWE edit mode: async (batched chunk re-sends)"), true);
                return 1;
            }))
            .then(Commands.literal("status").executes(ctx -> {
                java.util.UUID uuid = ctx.getSource().getPlayerOrException().getUUID();
                boolean async = EditModeRegistry.isAsync(uuid);
                ctx.getSource().sendSuccess(
                    () -> net.minecraft.network.chat.Component.literal("FAWE edit mode: " + (async ? "async" : "sync")), false);
                return 1;
            })));

        // CUI 显示控制：/fawecui 恢复显示并重发选区；off 隐藏；on 显式恢复。
        // 隐藏 = 服务端停发 CUI 包 + 客户端清空 CUI 状态（CuiHideSync）。
        dispatcher.register(Commands.literal("fawecui")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                SelViewRegistry.setMode(player, SelViewRegistry.Mode.CUI);
                ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                    "FAWE CUI: 已恢复显示并重发选区"), false);
                return 1;
            })
            .then(Commands.literal("off").executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                SelViewRegistry.setMode(player, SelViewRegistry.Mode.OFF);
                ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                    "FAWE CUI: 已隐藏（/fawecui 恢复）"), false);
                return 1;
            }))
            .then(Commands.literal("on").executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                SelViewRegistry.setMode(player, SelViewRegistry.Mode.CUI);
                ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                    "FAWE CUI: 已恢复显示并重发选区"), false);
                return 1;
            })));

        registerHistoryDataCommand(dispatcher);
    }

    private void registerHistoryDataCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        FabricConfiguration config = getConfig();
        dispatcher.register(Commands.literal("fawedata")
            .requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN))
            .then(Commands.literal("status").executes(ctx -> {
                ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                    "FAWE data: tiles=" + config.historyTiles
                        + ", tile-ops=" + config.tileOperations
                        + ", biomes=" + config.historyBiomes
                        + ", entities=" + config.historyEntities
                        + ", entity-uuid-skip=" + config.historyEntityUuidSkip), false);
                return 1;
            }))
            .then(Commands.literal("tiles")
                .then(Commands.literal("on").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.tiles", true, v -> config.historyTiles = v, "tiles")))
                .then(Commands.literal("off").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.tiles", false, v -> config.historyTiles = v, "tiles"))))
            .then(Commands.literal("tile-ops")
                .then(Commands.literal("on").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "tiles.operations", true, v -> config.tileOperations = v, "tile-ops")))
                .then(Commands.literal("off").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "tiles.operations", false, v -> config.tileOperations = v, "tile-ops"))))
            .then(Commands.literal("biomes")
                .then(Commands.literal("on").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.biomes", true, v -> config.historyBiomes = v, "biomes")))
                .then(Commands.literal("off").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.biomes", false, v -> config.historyBiomes = v, "biomes"))))
            .then(Commands.literal("entities")
                .then(Commands.literal("on").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.entities", true, v -> config.historyEntities = v, "entities")))
                .then(Commands.literal("off").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.entities", false, v -> config.historyEntities = v, "entities"))))
            .then(Commands.literal("entity-uuid-skip")
                .then(Commands.literal("on").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.entity-uuid-skip", true,
                    v -> config.historyEntityUuidSkip = v, "entity-uuid-skip")))
                .then(Commands.literal("off").executes(ctx -> setHistoryFlag(
                    ctx.getSource(), config, "history.entity-uuid-skip", false,
                    v -> config.historyEntityUuidSkip = v, "entity-uuid-skip")))));
    }

    private static int setHistoryFlag(
        CommandSourceStack source,
        FabricConfiguration config,
        String key,
        boolean value,
        java.util.function.Consumer<Boolean> setter,
        String name
    ) {
        setter.accept(value);
        config.saveBoolean(key, value);
        source.sendSuccess(
            () -> net.minecraft.network.chat.Component.literal("FAWE data: " + name + " = " + value), true);
        return 1;
    }

    private FabricPermissionsProvider getInitialPermissionsProvider() {
        FabricPermissionsProvider vanilla = new FabricPermissionsProvider.VanillaPermissionsProvider(platform);
        // fabric-api 内置权限模块可用时走它（LuckPerms Fabric 等权限 mod 生效），
        // 否则保持原版 op/creative 判定。
        FabricPermissionsProvider viaApi = FabricPermissionsProvider.FabricApiPermissionsProvider.create(vanilla);
        return viaApi != null ? viaApi : vanilla;
    }

    private void setupRegistries(MinecraftServer server) {
        // Ensure FAWE block registry (and block states) is initialized once from platform block registry data.
        BlockTypes.size();
        // Items
        for (Identifier name : server.registryAccess().lookupOrThrow(Registries.ITEM).keySet()) {
            String key = name.toString();
            if (ItemType.REGISTRY.get(key) == null) {
                ItemType.REGISTRY.register(key, new ItemType(key));
            }
        }
        // Entities
        for (Identifier name : server.registryAccess().lookupOrThrow(Registries.ENTITY_TYPE).keySet()) {
            String key = name.toString();
            if (EntityType.REGISTRY.get(key) == null) {
                EntityType.REGISTRY.register(key, new EntityType(key));
            }
        }
        // Biomes
        for (Identifier name : server.registryAccess().lookupOrThrow(Registries.BIOME).keySet()) {
            String key = name.toString();
            if (BiomeType.REGISTRY.get(key) == null) {
                BiomeType.REGISTRY.register(key, new BiomeType(key));
            }
        }
        // Tags
        server.registryAccess().lookupOrThrow(Registries.BLOCK).getTags().map(t -> t.key().location()).forEach(name -> {
            String key = name.toString();
            if (BlockCategory.REGISTRY.get(key) == null) {
                BlockCategory.REGISTRY.register(key, new BlockCategory(key));
            }
        });
        server.registryAccess().lookupOrThrow(Registries.ITEM).getTags().map(t -> t.key().location()).forEach(name -> {
            String key = name.toString();
            if (ItemCategory.REGISTRY.get(key) == null) {
                ItemCategory.REGISTRY.register(key, new ItemCategory(key));
            }
        });
        Registry<Biome> biomeRegistry = server.registryAccess().lookupOrThrow(Registries.BIOME);
        biomeRegistry.getTags().forEach(tag -> {
            String key = tag.key().location().toString();
            if (BiomeCategory.REGISTRY.get(key) == null) {
                BiomeCategory.REGISTRY.register(key, new BiomeCategory(
                    key,
                    () -> biomeRegistry.get(tag.key())
                        .stream()
                        .flatMap(HolderSet.Named::stream)
                        .map(Holder::value)
                        .map(FabricAdapter::adapt)
                        .collect(Collectors.toSet()))
                );
            }
        });
        // Features are not registered yet for 26.3 (Registries.CONFIGURED_FEATURE changed).
        // Structures
        for (Identifier name : server.registryAccess().lookupOrThrow(Registries.STRUCTURE).keySet()) {
            String key = name.toString();
            if (StructureType.REGISTRY.get(key) == null) {
                StructureType.REGISTRY.register(key, new StructureType(key));
            }
        }
        // Force lazy static init for generic game values used by parsers.
        GameModes.get("");
        WeatherTypes.get("");
    }

    private void onStartingServer(MinecraftServer minecraftServer) {
        final Path delChunks = workingDir.resolve(DELCHUNKS_FILE_NAME);
        if (Files.exists(delChunks)) {
            ChunkDeleter.runFromFile(delChunks, true);
        }
    }

    private void onStartServer(MinecraftServer minecraftServer) {
        initFawe();
        setupRegistries(minecraftServer);

        config.load();
        WorldEdit.getInstance().getEventBus().post(new ConfigurationLoadEvent(config));
        WorldEdit.getInstance().getEventBus().post(new PlatformReadyEvent(platform));
    }

    private void onStopServer(MinecraftServer minecraftServer) {
        WorldEdit worldEdit = WorldEdit.getInstance();
        worldEdit.getSessionManager().unload();
        WorldEdit.getInstance().getEventBus().post(new PlatformUnreadyEvent(platform));
        if (Fawe.instance() != null) {
            Fawe.instance().onDisable();
        }
    }

    private void initFawe() {
        if (Fawe.instance() != null) {
            return;
        }
        try {
            Fawe.set(new FaweFabric(this));
            Fawe.setupInjector();
            // FabricChunkGet now extends CharGetBlocks and provides real chunk access.
            Settings settings = Settings.settings();
            Settings.LIMITS defaultLimit = settings.LIMITS.get("default");
            if (defaultLimit != null) {
                // 2026-10-31 起放开：undo/历史链路已经 32M 方块大编辑实测稳定，
                // 关闭 fast placement 会让大编辑只能走逐块慢路径（~55万方块/秒）。
                defaultLimit.FAST_PLACEMENT = true;
            }
            settings.HISTORY.USE_DATABASE = false;
            settings.REGION_RESTRICTIONS = false;
        } catch (Exception e) {
            LOGGER.error("Failed to initialize FAWE for Fabric", e);
        }
    }

    private boolean skipEvents() {
        return platform == null || !platform.isHookingEvents();
    }

    private boolean skipInteractionEvent(Player player, InteractionHand hand) {
        return skipEvents() || hand != InteractionHand.MAIN_HAND || player.level().isClientSide() || !(player instanceof ServerPlayer);
    }

    private InteractionResult onLeftClickBlock(Player playerEntity, Level world, InteractionHand hand, BlockPos blockPos, Direction direction) {
        if (skipInteractionEvent(playerEntity, hand)) {
            return InteractionResult.PASS;
        }

        WorldEdit we = WorldEdit.getInstance();
        FabricPlayer player = adaptPlayer((ServerPlayer) playerEntity);
        FabricWorld localWorld = getWorld(world);
        Location pos = new Location(localWorld,
            blockPos.getX(),
            blockPos.getY(),
            blockPos.getZ()
        );
        com.sk89q.worldedit.util.Direction weDirection = FabricAdapter.adaptEnumFacing(direction);

        boolean result = we.handleBlockLeftClick(player, pos, weDirection) || we.handleArmSwing(player);
        debouncer.setLastInteraction(player, result);

        return result ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    private InteractionResult onRightClickBlock(Player playerEntity, Level world, InteractionHand hand, BlockHitResult blockHitResult) {
        if (skipInteractionEvent(playerEntity, hand)) {
            return InteractionResult.PASS;
        }

        WorldEdit we = WorldEdit.getInstance();
        FabricPlayer player = adaptPlayer((ServerPlayer) playerEntity);
        FabricWorld localWorld = getWorld(world);
        Location pos = new Location(localWorld,
            blockHitResult.getBlockPos().getX(),
            blockHitResult.getBlockPos().getY(),
            blockHitResult.getBlockPos().getZ()
        );
        com.sk89q.worldedit.util.Direction direction = FabricAdapter.adaptEnumFacing(blockHitResult.getDirection());

        boolean result = we.handleBlockRightClick(player, pos, direction) || we.handleRightClick(player);
        debouncer.setLastInteraction(player, result);

        return result ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    public void onLeftClickAir(ServerPlayer playerEntity, InteractionHand hand) {
        if (skipInteractionEvent(playerEntity, hand)) {
            return;
        }

        WorldEdit we = WorldEdit.getInstance();
        FabricPlayer player = adaptPlayer(playerEntity);

        Optional<Boolean> previousResult = debouncer.getDuplicateInteractionResult(player);
        if (previousResult.isPresent()) {
            return;
        }

        boolean result = we.handleArmSwing(player);
        debouncer.setLastInteraction(player, result);
    }

    private InteractionResult onRightClickItem(Player playerEntity, Level world, InteractionHand hand) {
        if (skipInteractionEvent(playerEntity, hand)) {
            return InteractionResult.PASS;
        }

        WorldEdit we = WorldEdit.getInstance();
        FabricPlayer player = adaptPlayer((ServerPlayer) playerEntity);

        Optional<Boolean> previousResult = debouncer.getDuplicateInteractionResult(player);
        if (previousResult.isPresent()) {
            return previousResult.get() ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }

        boolean result = we.handleRightClick(player);
        debouncer.setLastInteraction(player, result);

        return result ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /**
     * 磁盘历史恢复（FAWE 公开钩子 {@link LocalSession#loadSessionHistoryFromDisk}）：
     * 把 {@code history/<世界>/<uuid>/} 下既有的编辑装回会话，使 //undo 跨重启可用。
     * 同一世界重复调用幂等（LocalSession 内部按 currentWorld 判定跳过）。
     */
    private void onPlayerJoin(ServerPlayer player, MinecraftServer server) {
        if (player.level() instanceof ServerLevel serverLevel) {
            LocalSession session = getSession(player);
            session.loadSessionHistoryFromDisk(player.getUUID(), getWorld(serverLevel));
        }
    }

    private void onPlayerDisconnect(ServerGamePacketListenerImpl handler, MinecraftServer server) {
        debouncer.clearInteraction(adaptPlayer(handler.player));

        WorldEdit.getInstance().getEventBus()
            .post(new SessionIdleEvent(new FabricPlayer.SessionKeyImpl(handler.player)));
    }

    /**
     * Get the configuration.
     *
     * @return the Fabric configuration
     */
    FabricConfiguration getConfig() {
        return this.config;
    }

    /**
     * Get the session for a player.
     *
     * @param player the player
     * @return the session
     */
    public LocalSession getSession(ServerPlayer player) {
        checkNotNull(player);
        return WorldEdit.getInstance().getSessionManager().get(adaptPlayer(player));
    }

    /**
     * Get the WorldEdit proxy for the given world.
     *
     * @param world the world
     * @return the WorldEdit world
     */
    public FabricWorld getWorld(Level world) {
        checkNotNull(world);
        return new FabricWorld(world);
    }

    /**
     * Get the WorldEdit proxy for the platform.
     *
     * @return the WorldEdit platform
     */
    public Platform getPlatform() {
        return this.platform;
    }

    /**
     * Get the working directory where WorldEdit's files are stored.
     *
     * @return the working directory
     */
    public Path getWorkingDir() {
        return this.workingDir;
    }

    /**
     * Get the version of the WorldEdit-Fabric implementation.
     *
     * @return a version string
     */
    String getInternalVersion() {
        return container.getMetadata().getVersion().getFriendlyString();
    }

    public void setPermissionsProvider(FabricPermissionsProvider provider) {
        this.provider = provider;
    }

    public FabricPermissionsProvider getPermissionsProvider() {
        return provider;
    }
}
