package me.rrs.headdrop.util;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class ItemUtils {

    public void addLore(ItemStack head, List<String> rawLore, Player killer) {
        if (head == null || rawLore == null || rawLore.isEmpty()) return;

        ItemMeta itemMeta = head.getItemMeta();
        if (itemMeta == null) return;

        List<Component> finalLore = new ArrayList<>(rawLore.size());
        String killerName = killer != null ? killer.getName() : "Unknown";
        String dateStr = LocalDate.now().toString();
        String weaponName = killer != null ? killer.getInventory().getItemInMainHand().getType().toString() : "Unknown";
        boolean papiEnabled = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        var serializer = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand();

        for (String lore : rawLore) {
            if (lore != null && !lore.isEmpty()) {
                String processedLore = lore
                        .replace("{KILLER}", killerName)
                        .replace("{DATE}", dateStr)
                        .replace("{WEAPON}", weaponName);
                if (papiEnabled) {
                    processedLore = PlaceholderAPI.setPlaceholders(killer, processedLore);
                }
                finalLore.add(serializer.deserialize(processedLore)
                        .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            }
        }

        itemMeta.lore(finalLore);
        SkullCreator.markAsHeadDropItem(itemMeta);
        head.setItemMeta(itemMeta);
    }

}