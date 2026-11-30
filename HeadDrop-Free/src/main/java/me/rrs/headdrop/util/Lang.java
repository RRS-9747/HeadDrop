package me.rrs.headdrop.util;

import me.clip.placeholderapi.PlaceholderAPI;
import me.rrs.headdrop.HeadDrop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public class Lang {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    public void msg(String prefix, String path, Player player) {
        msg(prefix, path, "", "", player);
    }

    public void msg(String prefix, String path, String placeholder, String obj, Player player) {
        String message = HeadDrop.getInstance().getLang().getString(path, "");
        if (placeholder != null && !placeholder.isEmpty() && obj != null) {
            message = message.replace(placeholder, obj);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            message = PlaceholderAPI.setPlaceholders(player, message);
        }

        Component component = MINI_MESSAGE.deserialize(prefix + " " + message);
        player.sendMessage(component);
    }

    public void noPerm(Player player) {
        msg("<red><bold>[HeadDrop]<reset>", "Permission-Error", player);
    }

    public void pcmd() {
        String raw = HeadDrop.getInstance().getLang().getString("Player-Command", "This is a player-only command!");
        String plain = PlainTextComponentSerializer.plainText().serialize(MINI_MESSAGE.deserialize(raw));
        HeadDrop.getInstance().getLogger().warning(plain);
    }
}
