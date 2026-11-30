package me.rrs.headdrop.util;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class ItemUtils {

    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.legacyAmpersand();

    public void addLore(ItemStack head, List<String> rawLore, Player killer) {
        addLore(head, rawLore, killer, null);
    }

    public void addLore(ItemStack head, List<String> rawLore, Player killer, LivingEntity victim) {
        if (head == null || rawLore == null || rawLore.isEmpty()) return;

        ItemMeta itemMeta = head.getItemMeta();
        if (itemMeta == null) return;

        List<Component> finalLore = new ArrayList<>(rawLore.size());
        String killerName = killer != null ? killer.getName() : "Unknown";
        String dateStr = LocalDate.now().toString();
        String weaponName = killer != null ? killer.getInventory().getItemInMainHand().getType().toString() : "Unknown";
        String worldName = "Unknown";
        String biomeName = "Unknown";
        String coords = "Unknown";
        String deathCause = "Unknown";

        if (victim != null) {
            Location loc = victim.getLocation();
            if (loc.getWorld() != null) {
                worldName = loc.getWorld().getName();
                try {
                    biomeName = loc.getBlock().getBiome().getKey().getKey();
                } catch (Throwable ignored) {}
            }
            coords = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
            EntityDamageEvent lastDamage = victim.getLastDamageCause();
            if (lastDamage != null) {
                deathCause = lastDamage.getCause().name();
            }
        }

        boolean papiEnabled = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");

        for (String lore : rawLore) {
            if (lore != null && !lore.isEmpty()) {
                String processedLore = lore
                        .replace("{KILLER}", killerName)
                        .replace("{DATE}", dateStr)
                        .replace("{WEAPON}", weaponName)
                        .replace("{WORLD}", worldName)
                        .replace("{BIOME}", biomeName)
                        .replace("{COORDS}", coords)
                        .replace("{DEATH_CAUSE}", deathCause);
                if (papiEnabled) {
                    processedLore = PlaceholderAPI.setPlaceholders(killer, processedLore);
                }
                finalLore.add(AMPERSAND.deserialize(processedLore)
                        .decoration(TextDecoration.ITALIC, false));
            }
        }

        itemMeta.lore(finalLore);
        SkullCreator.markAsHeadDropItem(itemMeta);
        head.setItemMeta(itemMeta);
    }
}
