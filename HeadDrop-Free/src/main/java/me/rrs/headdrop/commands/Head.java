package me.rrs.headdrop.commands;

import me.rrs.headdrop.util.Lang;
import me.rrs.headdrop.util.SkullCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public class Head implements CommandExecutor {

    private final Lang lang = new Lang();

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            lang.pcmd();
            return true;
        }
        if (!player.hasPermission("headdrop.head")) {
            lang.noPerm(player);
            return true;
        }

        boolean other = args.length > 0;
        String targetName = other ? args[0] : player.getName();
        ItemStack skull = SkullCreator.createSkullWithName(targetName);
        player.getInventory().addItem(skull).values()
                .forEach(overflow -> player.getWorld().dropItem(player.getLocation(), overflow));

        String messageKey = other ? "Head-Success" : "MyHead-Success";
        lang.msg("<green><bold>[HeadDrop]<reset>", messageKey, other ? "%player%" : "", other ? targetName : "", player);
        return true;
    }
}
