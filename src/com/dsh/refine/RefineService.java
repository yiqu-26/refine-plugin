package com.dsh.refine;

import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 熔炉淬炼：物品放上格、淬炼石放下格，按配置时间计时，完成后结算。
 */
public class RefineService {

    private final RefinePlugin plugin;
    private final Map<String, Job> jobs = new HashMap<String, Job>();
    private final Random random = new Random();
    private BukkitTask task;

    public RefineService(RefinePlugin plugin) {
        this.plugin = plugin;
    }

    private static class Job {
        UUID player;
        int seconds;
    }

    public void start() {
        task = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        jobs.clear();
    }

    public int runningJobs() {
        return jobs.size();
    }

    private String key(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    /** 玩家打开熔炉 / 放入物品时调用，登记一个淬炼任务 */
    public void register(Block block) {
        if (!(block.getState() instanceof Furnace)) {
            return;
        }
        Furnace furnace = (Furnace) block.getState();
        FurnaceInventory inv = furnace.getInventory();
        if (!plugin.isRefinable(inv.getSmelting())) {
            return;
        }
        if (ItemUtil.getStoneId(inv.getFuel(), plugin.getStones()) == null) {
            return;
        }
        String k = key(block.getLocation());
        if (!jobs.containsKey(k)) {
            Job job = new Job();
            job.seconds = 0;
            jobs.put(k, job);
        }
    }

    private void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getOpenInventory() != null
                    && p.getOpenInventory().getType() == org.bukkit.event.inventory.InventoryType.FURNACE) {
                InventoryHolder holder = p.getOpenInventory().getTopInventory().getHolder();
                if (holder instanceof Furnace) {
                    register(((Furnace) holder).getBlock());
                }
            }
        }

        Iterator<Map.Entry<String, Job>> it = jobs.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Job> entry = it.next();
            String[] parts = entry.getKey().split(":");
            World world = plugin.getServer().getWorld(parts[0]);
            if (world == null) {
                it.remove();
                continue;
            }
            Block block = world.getBlockAt(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
            if (!(block.getState() instanceof Furnace)) {
                it.remove();
                continue;
            }
            Furnace furnace = (Furnace) block.getState();
            FurnaceInventory inv = furnace.getInventory();
            ItemStack input = inv.getSmelting();
            ItemStack fuel = inv.getFuel();
            String stoneId = ItemUtil.getStoneId(fuel, plugin.getStones());
            if (!plugin.isRefinable(input) || stoneId == null) {
                it.remove();
                continue;
            }
            Job job = entry.getValue();
            job.seconds++;
            if (job.seconds < plugin.getRefineSeconds()) {
                continue;
            }
            job.seconds = 0;
            refine(block, furnace, inv, input, fuel, stoneId);
        }
    }

    private void refine(Block block, Furnace furnace, FurnaceInventory inv,
                        ItemStack input, ItemStack fuel, String stoneId) {
        StoneType stone = plugin.getStones().get(stoneId);
        if (stone == null) {
            return;
        }
        int stars = ItemUtil.getStars(input);
        Map<String, Integer> attrs = ItemUtil.getAttrs(input);
        String baseName = ItemUtil.getBaseName(input);
        boolean success = random.nextDouble() < stone.successRate;

        if (success) {
            stars = Math.min(plugin.getMaxStars(), stars + 1);
            for (Map.Entry<String, int[]> gain : stone.gains.entrySet()) {
                int[] range = gain.getValue();
                if (range == null || range.length < 2) {
                    continue;
                }
                int add = range[0] + random.nextInt(Math.max(1, range[1] - range[0] + 1));
                Integer old = attrs.get(gain.getKey());
                attrs.put(gain.getKey(), (old == null ? 0 : old) + add);
            }
        } else {
            stars = Math.max(0, stars - plugin.getFailLoss());
        }

        ItemUtil.write(input, stars, attrs, baseName, plugin);
        inv.setSmelting(input);

        if (fuel != null) {
            int amount = fuel.getAmount() - 1;
            if (amount <= 0) {
                inv.setFuel(null);
            } else {
                fuel.setAmount(amount);
                inv.setFuel(fuel);
            }
        }

        Location loc = block.getLocation().add(0.5, 0.6, 0.5);
        World world = loc.getWorld();
        if (success) {
            world.playSound(loc, Sound.LEVEL_UP, 0.8f, 1.2f);
            world.playEffect(loc, Effect.FIREWORKS_SPARK, 0);
            world.playEffect(loc, Effect.HAPPY_VILLAGER, 0);
        } else {
            world.playSound(loc, Sound.ANVIL_BREAK, 0.8f, 0.7f);
            world.playEffect(loc, Effect.SMOKE, 4);
        }

        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= 64) {
                plugin.getEquipmentListener().applyStats(p);
            }
        }
        String resultKey = success ? "refine-success" : "refine-fail";
        String resultMsg = plugin.getMsg(resultKey, success ? "&a淬炼成功！" : "&c淬炼失败！")
                .replace("%stars%", String.valueOf(stars));
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= 64) {
                p.sendMessage(plugin.prefix() + resultMsg);
                break;
            }
        }
    }
}
