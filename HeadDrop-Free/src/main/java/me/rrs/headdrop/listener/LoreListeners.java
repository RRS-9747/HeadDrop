package me.rrs.headdrop.listener;

import com.google.gson.JsonParseException;
import me.rrs.headdrop.HeadDrop;
import me.rrs.headdrop.util.SkullCreator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Skull;
import org.bukkit.block.TileState;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class LoreListeners implements Listener {

    private final NamespacedKey loreKey;
    private final NamespacedKey nameKey;
    private final String pluginNamespace;

    public LoreListeners() {
        HeadDrop plugin = HeadDrop.getInstance();
        this.loreKey = new NamespacedKey(plugin, "headdrop_lore");
        this.nameKey = new NamespacedKey(plugin, "headdrop_name");
        this.pluginNamespace = loreKey.getNamespace();
    }

    private boolean hasForeignKeys(PersistentDataContainer container) {
        for (NamespacedKey key : container.getKeys()) {
            if (!pluginNamespace.equals(key.getNamespace())) {
                return true;
            }
        }
        return false;
    }

    private boolean isHeadDropItem(ItemMeta meta) {
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (hasForeignKeys(pdc)) {
            return false;
        }
        NamespacedKey markerKey = SkullCreator.getHeadMarkerKey();
        if (markerKey != null && pdc.has(markerKey, PersistentDataType.BYTE)) {
            return true;
        }
        for (NamespacedKey key : pdc.getKeys()) {
            if (pluginNamespace.equals(key.getNamespace())) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (item.getType() != Material.PLAYER_HEAD || !item.hasItemMeta())
            return;

        ItemMeta meta = item.getItemMeta();
        if (meta == null || !isHeadDropItem(meta))
            return;

        Block block = event.getBlockPlaced();
        if (!(block.getState() instanceof TileState tileState))
            return;

        PersistentDataContainer container = tileState.getPersistentDataContainer();
        boolean updated = false;

        if (meta.hasLore() && meta.lore() != null) {
            try {
                String lore = meta.lore().stream()
                        .map(component -> GsonComponentSerializer.gson().serialize(component))
                        .collect(Collectors.joining("\n"));
                container.set(loreKey, PersistentDataType.STRING, lore);
                updated = true;
            } catch (Exception ignored) {
            }
        }

        if (meta.hasDisplayName() && meta.displayName() != null) {
            try {
                String name = GsonComponentSerializer.gson().serialize(meta.displayName());
                container.set(nameKey, PersistentDataType.STRING, name);
                updated = true;
            } catch (Exception ignored) {
            }
        }

        if (updated) {
            tileState.update();
        }
    }

    private boolean isPlayerHeadBlock(Block block) {
        Material type = block.getType();
        return type == Material.PLAYER_HEAD || type == Material.PLAYER_WALL_HEAD;
    }

    private boolean isPreservedHeadDropSkull(Skull skull) {
        PersistentDataContainer container = skull.getPersistentDataContainer();
        if (hasForeignKeys(container)) {
            return false;
        }
        return container.has(loreKey, PersistentDataType.STRING)
                || container.has(nameKey, PersistentDataType.STRING);
    }

    private boolean applySkullData(Skull skull, ItemStack drop) {
        if (drop == null || drop.getType() != Material.PLAYER_HEAD)
            return false;

        ItemMeta meta = drop.getItemMeta();
        if (meta == null || hasForeignKeys(meta.getPersistentDataContainer()))
            return false;

        PersistentDataContainer container = skull.getPersistentDataContainer();
        String nameString = container.get(nameKey, PersistentDataType.STRING);
        String loreString = container.get(loreKey, PersistentDataType.STRING);

        if (nameString != null) {
            try {
                meta.displayName(GsonComponentSerializer.gson().deserialize(nameString));
            } catch (Exception ignored) {
            }
        }

        if (loreString != null) {
            try {
                String delimiter = loreString.contains("\n") ? "\n" : "§";
                List<Component> loreComponents = Arrays.stream(loreString.split(delimiter))
                        .map(json -> {
                            try {
                                return GsonComponentSerializer.gson().deserialize(json);
                            } catch (JsonParseException e) {
                                return Component.empty();
                            }
                        })
                        .collect(Collectors.toList());
                meta.lore(loreComponents);
            } catch (Exception ignored) {
            }
        }

        SkullCreator.markAsHeadDropItem(meta);
        drop.setItemMeta(meta);
        return true;
    }

    private void dropPreservedSkull(Block block, Skull skull, boolean applyPhysics, float dropChance) {
        Collection<ItemStack> drops = block.getDrops();
        block.setType(Material.AIR, applyPhysics);

        if (dropChance <= 0.0f)
            return;
        if (dropChance < 1.0f && ThreadLocalRandom.current().nextFloat() > dropChance)
            return;

        for (ItemStack drop : drops) {
            if (drop == null || drop.getType().isAir())
                continue;
            applySkullData(skull, drop);
            block.getWorld().dropItemNaturally(block.getLocation(), drop);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBlockDropItem(BlockDropItemEvent event) {
        if (event.getPlayer().getGameMode() == GameMode.CREATIVE)
            return;
        if (!(event.getBlockState() instanceof Skull skull))
            return;
        if (!isPreservedHeadDropSkull(skull))
            return;

        for (Item droppedEntity : event.getItems()) {
            ItemStack drop = droppedEntity.getItemStack();
            if (applySkullData(skull, drop)) {
                droppedEntity.setItemStack(drop);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFromTo(BlockFromToEvent event) {
        Block toBlock = event.getToBlock();
        if (!isPlayerHeadBlock(toBlock))
            return;
        if (!(toBlock.getState() instanceof Skull skull))
            return;
        if (!isPreservedHeadDropSkull(skull))
            return;

        dropPreservedSkull(toBlock, skull, false, 1.0f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        handlePistonBlocks(event.getBlocks());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        handlePistonBlocks(event.getBlocks());
    }

    private void handlePistonBlocks(List<Block> blocks) {
        for (Block block : blocks) {
            if (!isPlayerHeadBlock(block))
                continue;
            if (!(block.getState() instanceof Skull skull))
                continue;
            if (!isPreservedHeadDropSkull(skull))
                continue;

            dropPreservedSkull(block, skull, false, 1.0f);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        handleExplosionBlocks(event.blockList(), event.getYield());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        handleExplosionBlocks(event.blockList(), event.getYield());
    }

    private void handleExplosionBlocks(List<Block> blocks, float yield) {
        Iterator<Block> it = blocks.iterator();
        while (it.hasNext()) {
            Block block = it.next();
            if (!isPlayerHeadBlock(block))
                continue;
            if (!(block.getState() instanceof Skull skull))
                continue;
            if (!isPreservedHeadDropSkull(skull))
                continue;

            it.remove();
            dropPreservedSkull(block, skull, true, yield);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!HeadDrop.getInstance().getConfiguration().getBoolean("Config.Block-Anvil-Rename", false)) {
            return;
        }

        ItemStack first = event.getInventory().getFirstItem();
        ItemStack result = event.getResult();
        if (first == null || result == null || first.getType() != Material.PLAYER_HEAD || !first.hasItemMeta()) {
            return;
        }

        ItemMeta firstMeta = first.getItemMeta();
        if (firstMeta == null || !isHeadDropItem(firstMeta)) {
            return;
        }

        ItemMeta resultMeta = result.getItemMeta();
        Component firstName = firstMeta.displayName();
        Component resultName = resultMeta != null ? resultMeta.displayName() : null;
        if (!Objects.equals(firstName, resultName)) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInspectSkull(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!event.getPlayer().isSneaking()) {
            return;
        }
        if (!HeadDrop.getInstance().getConfiguration().getBoolean("Config.Inspect-Placed-Heads", true)) {
            return;
        }

        // Allow sneaking to place blocks against placed skulls without interference
        ItemStack handItem = event.getItem();
        if (handItem != null && !handItem.getType().isAir() && handItem.getType().isBlock()) {
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null || !isPlayerHeadBlock(block)) return;
        if (!(block.getState() instanceof Skull skull)) return;
        if (!isPreservedHeadDropSkull(skull)) return;

        event.setCancelled(true);

        PersistentDataContainer container = skull.getPersistentDataContainer();
        String nameString = container.get(nameKey, PersistentDataType.STRING);
        String loreString = container.get(loreKey, PersistentDataType.STRING);

        Component title = Component.text("Placed Head", NamedTextColor.YELLOW);
        if (nameString != null) {
            try {
                title = GsonComponentSerializer.gson().deserialize(nameString);
            } catch (Exception ignored) {
            }
        }

        var player = event.getPlayer();
        player.sendMessage(Component.text("[HeadDrop] ", NamedTextColor.GOLD).append(title));

        if (loreString != null && !loreString.isBlank()) {
            String delimiter = loreString.contains("\n") ? "\n" : "§";
            for (String json : loreString.split(delimiter)) {
                try {
                    Component line = GsonComponentSerializer.gson().deserialize(json);
                    player.sendMessage(Component.text(" • ", NamedTextColor.DARK_GRAY).append(line));
                } catch (Exception ignored) {
                }
            }
        }
    }
}