package com.dsh.refine;

import org.bukkit.Bukkit;
import org.bukkit.block.Furnace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;

/**
 * 监听熔炉交互，登记淬炼任务
 */
public class FurnaceListener implements Listener {

    private final RefinePlugin plugin;

    public FurnaceListener(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getType() != InventoryType.FURNACE) {
            return;
        }
        if (!(event.getInventory().getHolder() instanceof Furnace)) {
            return;
        }
        final Furnace furnace = (Furnace) event.getInventory().getHolder();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                plugin.getService().register(furnace.getBlock());
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getType() != InventoryType.FURNACE) {
            return;
        }
        if (!(event.getInventory().getHolder() instanceof Furnace)) {
            return;
        }
        final Furnace furnace = (Furnace) event.getInventory().getHolder();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                plugin.getService().register(furnace.getBlock());
            }
        });
    }

    @EventHandler
    public void onBurn(FurnaceBurnEvent event) {
        String stoneId = ItemUtil.getStoneId(event.getFuel(), plugin.getStones());
        if (stoneId != null) {
            // 淬炼石不参与原版燃烧，由插件自己计时并消耗
            event.setCancelled(true);
            plugin.getService().register(event.getBlock());
        }
    }
}
