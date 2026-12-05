package com.dsh.refine;

import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * 熔炉淬炼（走原版烧炼流程，自带火焰和箭头进度条）：
 *  - 只有淬炼石能作为燃料，且燃烧时间刚好一次烧炼（200 tick = 10 秒）
 *  - 烧炼完成时把产物换成升/降星后的装备，出现在右侧结果格
 */
public class FurnaceListener implements Listener {

    private final RefinePlugin plugin;
    /** 记录每个熔炉当前烧的是哪种淬炼石（燃料入炉时石头就被消耗了，烧炼完成时查不到） */
    private final Map<String, String> burningStone = new HashMap<String, String>();

    public FurnaceListener(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(FurnaceBurnEvent event) {
        Block block = event.getBlock();
        if (!(block.getState() instanceof Furnace)) {
            return;
        }
        Furnace furnace = (Furnace) block.getState();
        ItemStack input = furnace.getInventory().getSmelting();
        if (!plugin.isRefinable(input)) {
            return;
        }
        if (ItemUtil.getStars(input) >= plugin.getStarTable().maxStars) {
            event.setCancelled(true);
            notifyNearby(block, plugin.getMsg("max-stars", "&c已达最高 %max% 星")
                    .replace("%max%", String.valueOf(plugin.getStarTable().maxStars)));
            return;
        }
        String stoneId = ItemUtil.getStoneId(event.getFuel(), plugin.getStones());
        if (stoneId == null) {
            // 普通燃料不能淬炼
            event.setCancelled(true);
            burningStone.remove(key(block));
            return;
        }
        burningStone.put(key(block), stoneId);
        // 一颗淬炼石刚好够一次烧炼
        event.setBurnTime(200);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSmelt(FurnaceSmeltEvent event) {
        ItemStack source = event.getSource();
        if (!plugin.isRefinable(source)) {
            return;
        }
        int stars = ItemUtil.getStars(source);
        if (stars >= plugin.getStarTable().maxStars) {
            event.setCancelled(true);
            return;
        }

        Block block = event.getBlock();
        String stoneId = burningStone.remove(key(block));
        if (stoneId == null && block.getState() instanceof Furnace) {
            Furnace furnace = (Furnace) block.getState();
            stoneId = ItemUtil.getStoneId(furnace.getInventory().getFuel(), plugin.getStones());
        }
        StoneType stone = stoneId == null ? null : plugin.getStones().get(stoneId);
        double successRate = stone == null ? 0 : stone.rateFor(stars);
        boolean success = Math.random() < successRate;

        int newStars = success ? stars + 1 : Math.max(0, stars - 1);
        ItemStack result;
        if (newStars <= 0) {
            result = ItemUtil.reset(source);
        } else {
            result = source.clone();
            result.setAmount(1);
            ItemUtil.apply(result, newStars, plugin.getStarTable().attrsFor(result.getType(), newStars), plugin);
        }
        event.setResult(result);

        if (success) {
            block.getWorld().playSound(block.getLocation(), org.bukkit.Sound.LEVEL_UP, 0.8f, 1.2f);
        } else {
            block.getWorld().playSound(block.getLocation(), org.bukkit.Sound.ANVIL_BREAK, 0.8f, 0.7f);
        }
        String text = plugin.getMsg(success ? "refine-success" : "refine-fail",
                success ? "&a淬炼成功！当前 &e%stars% &a星" : "&c淬炼失败，降至 %stars% 星");
        notifyNearby(block, text.replace("%stars%", String.valueOf(newStars)));
    }

    private String key(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    private void notifyNearby(Block block, String msg) {
        for (Player p : block.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(block.getLocation()) <= 64) {
                p.sendMessage(plugin.prefix() + msg);
            }
        }
    }
}
