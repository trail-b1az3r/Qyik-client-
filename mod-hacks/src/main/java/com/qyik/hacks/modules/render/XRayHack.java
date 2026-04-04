package com.qyik.hacks.modules.render;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * XRay shows only valuable ore blocks and makes everything else transparent/invisible.
 * Uses chunk rebuild triggering to apply visibility changes without a mixin-based approach.
 * The actual block transparency is handled by the XRay mixin which checks isVisible().
 */
public class XRayHack extends HackModule {

    private final Setting<Boolean> showDiamonds = booleanSetting("Diamonds", "Show diamond ore", true);
    private final Setting<Boolean> showIron = booleanSetting("Iron", "Show iron ore", true);
    private final Setting<Boolean> showGold = booleanSetting("Gold", "Show gold ore", true);
    private final Setting<Boolean> showEmerald = booleanSetting("Emeralds", "Show emerald ore", true);
    private final Setting<Boolean> showAncientDebris = booleanSetting("Ancient Debris", "Show ancient debris", true);
    private final Setting<Boolean> showLapis = booleanSetting("Lapis", "Show lapis lazuli ore", true);
    private final Setting<Boolean> showRedstone = booleanSetting("Redstone", "Show redstone ore", true);
    private final Setting<Boolean> showCopper = booleanSetting("Copper", "Show copper ore", true);
    private final Setting<Boolean> showCoal = booleanSetting("Coal", "Show coal ore", false);
    private final Setting<Boolean> showChests = booleanSetting("Chests", "Show chests and barrels", true);
    private final Setting<Boolean> showSpawners = booleanSetting("Spawners", "Show mob spawners", true);

    /** Cached set of visible blocks, rebuilt when settings change. */
    private final Set<Block> visibleBlocks = new HashSet<>();
    private boolean needsRebuild = true;

    public XRayHack() {
        super("XRay", "See ores through walls", Category.RENDER, GLFW.GLFW_KEY_X);

        // Register change listeners to trigger chunk rebuild
        showDiamonds.onChange(v -> markDirty());
        showIron.onChange(v -> markDirty());
        showGold.onChange(v -> markDirty());
        showEmerald.onChange(v -> markDirty());
        showAncientDebris.onChange(v -> markDirty());
        showLapis.onChange(v -> markDirty());
        showRedstone.onChange(v -> markDirty());
        showCopper.onChange(v -> markDirty());
        showCoal.onChange(v -> markDirty());
        showChests.onChange(v -> markDirty());
        showSpawners.onChange(v -> markDirty());
    }

    @Override
    public void onEnable() {
        super.onEnable();
        needsRebuild = true;
        rebuildVisibleBlocks();
        reloadChunks();
    }

    @Override
    public void onDisable() {
        super.onDisable();
        reloadChunks();
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        if (needsRebuild) {
            rebuildVisibleBlocks();
            reloadChunks();
        }
    }

    private void markDirty() {
        needsRebuild = true;
    }

    /**
     * Rebuild the set of blocks that should remain visible.
     */
    private void rebuildVisibleBlocks() {
        visibleBlocks.clear();

        // Always show bedrock, liquids, and portals
        visibleBlocks.add(Blocks.BEDROCK);
        visibleBlocks.add(Blocks.WATER);
        visibleBlocks.add(Blocks.LAVA);
        visibleBlocks.add(Blocks.NETHER_PORTAL);
        visibleBlocks.add(Blocks.END_PORTAL);
        visibleBlocks.add(Blocks.END_PORTAL_FRAME);

        if (showDiamonds.getValue()) {
            visibleBlocks.add(Blocks.DIAMOND_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_DIAMOND_ORE);
            visibleBlocks.add(Blocks.DIAMOND_BLOCK);
        }
        if (showIron.getValue()) {
            visibleBlocks.add(Blocks.IRON_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_IRON_ORE);
            visibleBlocks.add(Blocks.RAW_IRON_BLOCK);
        }
        if (showGold.getValue()) {
            visibleBlocks.add(Blocks.GOLD_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_GOLD_ORE);
            visibleBlocks.add(Blocks.NETHER_GOLD_ORE);
            visibleBlocks.add(Blocks.RAW_GOLD_BLOCK);
        }
        if (showEmerald.getValue()) {
            visibleBlocks.add(Blocks.EMERALD_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_EMERALD_ORE);
            visibleBlocks.add(Blocks.EMERALD_BLOCK);
        }
        if (showAncientDebris.getValue()) {
            visibleBlocks.add(Blocks.ANCIENT_DEBRIS);
        }
        if (showLapis.getValue()) {
            visibleBlocks.add(Blocks.LAPIS_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_LAPIS_ORE);
        }
        if (showRedstone.getValue()) {
            visibleBlocks.add(Blocks.REDSTONE_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_REDSTONE_ORE);
        }
        if (showCopper.getValue()) {
            visibleBlocks.add(Blocks.COPPER_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_COPPER_ORE);
            visibleBlocks.add(Blocks.RAW_COPPER_BLOCK);
        }
        if (showCoal.getValue()) {
            visibleBlocks.add(Blocks.COAL_ORE);
            visibleBlocks.add(Blocks.DEEPSLATE_COAL_ORE);
        }
        if (showChests.getValue()) {
            visibleBlocks.add(Blocks.CHEST);
            visibleBlocks.add(Blocks.TRAPPED_CHEST);
            visibleBlocks.add(Blocks.ENDER_CHEST);
            visibleBlocks.add(Blocks.BARREL);
            visibleBlocks.add(Blocks.SHULKER_BOX);
        }
        if (showSpawners.getValue()) {
            visibleBlocks.add(Blocks.SPAWNER);
            visibleBlocks.add(Blocks.TRIAL_SPAWNER);
        }

        needsRebuild = false;
    }

    /**
     * Check if a block should be visible while XRay is active.
     * Called by the XRay mixin.
     */
    public boolean isBlockVisible(Block block) {
        return visibleBlocks.contains(block);
    }

    /**
     * Force all loaded chunks to rebuild their render buffers.
     */
    private void reloadChunks() {
        if (mc.worldRenderer != null) {
            mc.worldRenderer.reload();
        }
    }

    @Override
    public String getHudInfo() {
        return "[" + visibleBlocks.size() + " blocks]";
    }
}
