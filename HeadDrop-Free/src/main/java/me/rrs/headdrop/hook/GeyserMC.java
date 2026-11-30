package me.rrs.headdrop.hook;

import me.rrs.headdrop.database.EntityHead;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class GeyserMC {

    private static final List<EntityHead> ALL_HEADS = List.of(EntityHead.values());

    public static boolean isGeyserEnabled() {
        return Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot");
    }

    public static void register() {
        if (!isGeyserEnabled()) return;
        GeyserBridge.register();
    }

    public static boolean isBedrockPlayer(Player player) {
        if (player == null || !isGeyserEnabled()) return false;
        try {
            return GeyserBridge.isBedrockPlayer(player);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void openHeadGUI(Player player) {
        openHeadGUI(player, ALL_HEADS, 0);
    }

    public static void openHeadGUI(Player player, List<EntityHead> allHeads, int page) {
        if (!isBedrockPlayer(player)) return;
        GeyserBridge.openHeadGUI(player, allHeads, page);
    }

    /**
     * Isolated bridge so Geyser/Cumulus classes are only loaded when Geyser-Spigot is installed.
     */
    private static final class GeyserBridge implements org.geysermc.geyser.api.event.EventRegistrar {

        private static void register() {
            org.geysermc.geyser.api.GeyserApi.api().eventBus().subscribe(
                    new GeyserBridge(),
                    org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent.class,
                    GeyserBridge::onDefineCustomSkulls);
        }

        private static void onDefineCustomSkulls(org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent event) {
            for (EntityHead head : ALL_HEADS) {
                event.register(head.getHeadHash(),
                        org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent.SkullTextureType.PROFILE);
            }
        }

        private static boolean isBedrockPlayer(Player player) {
            return org.geysermc.geyser.api.GeyserApi.api().isBedrockPlayer(player.getUniqueId());
        }

        private static void openHeadGUI(Player player, List<EntityHead> allHeads, int page) {
            org.geysermc.geyser.api.connection.GeyserConnection connection =
                    org.geysermc.geyser.api.GeyserApi.api().connectionByUuid(player.getUniqueId());
            if (connection == null) return;

            int itemsPerPage = 10;
            int totalPages = Math.max(1, (int) Math.ceil((double) allHeads.size() / itemsPerPage));
            final int currentPage = Math.max(0, Math.min(page, totalPages - 1));
            int start = currentPage * itemsPerPage;
            int end = Math.min(start + itemsPerPage, allHeads.size());

            org.geysermc.cumulus.form.SimpleForm.Builder builder = org.geysermc.cumulus.form.SimpleForm.builder()
                    .title("Head Collection (" + (currentPage + 1) + "/" + totalPages + ")")
                    .content("Total Heads: " + allHeads.size() + "\nSelect a head to claim:");

            List<Runnable> actions = new ArrayList<>();

            if (currentPage > 0) {
                builder.button("◀ Previous Page");
                actions.add(() -> openHeadGUI(player, allHeads, currentPage - 1));
            }

            for (int i = start; i < end; i++) {
                EntityHead head = allHeads.get(i);
                String displayName = head.name().replace("_", " ");
                builder.button(displayName);
                actions.add(() -> {
                    if (player.hasPermission("headdrop.gui.move")
                            || player.hasPermission("headdrop.take")
                            || player.hasPermission("headdrop.head")) {
                        var skull = head.getSkull(true);
                        if (skull != null) {
                            player.getInventory().addItem(skull).values()
                                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
                            player.sendMessage("§aClaimed " + displayName + "!");
                        }
                    } else {
                        player.sendMessage("§cYou don't have permission to claim heads!");
                    }
                });
            }

            if (currentPage < totalPages - 1) {
                builder.button("▶ Next Page");
                actions.add(() -> openHeadGUI(player, allHeads, currentPage + 1));
            }

            builder.validResultHandler((form, response) -> {
                int idx = response.clickedButtonId();
                if (idx >= 0 && idx < actions.size()) {
                    actions.get(idx).run();
                }
            });

            connection.sendForm(builder);
        }
    }
}
