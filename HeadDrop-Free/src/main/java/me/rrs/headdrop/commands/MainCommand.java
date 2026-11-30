package me.rrs.headdrop.commands;

import me.rrs.headdrop.HeadDrop;
import me.rrs.headdrop.util.Lang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;
import java.util.logging.Level;

public class MainCommand implements CommandExecutor, TabCompleter {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private final Lang lang = new Lang();

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(MINI_MESSAGE.deserialize("<gold>HeadDrop by RRS</gold>"));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "help" -> sendHelpMessage(sender);
            case "reload" -> reloadConfigAndLang(sender);
            case "leaderboard" -> showLeaderboard(sender);
            case "debug" -> generateDebugFile(sender);
            case "gui" -> openGUI(sender);
        }
        return true;
    }

    private void sendHelpMessage(CommandSender sender) {
        if (!(sender instanceof Player player)) return;

        Component message = MINI_MESSAGE.deserialize("""
                <dark_green>HeadDrop</dark_green> <reset>plugin by RRS.

                <aqua>> <light_purple>/headdrop help</light_purple> <reset>-> you already discovered it!

                <aqua>> <light_purple>/headdrop gui</light_purple> <reset>-> open the Head GUI.

                <aqua>> <light_purple>/headdrop leaderboard</light_purple> <reset>-> view top head hunters.

                <aqua>> <light_purple>/headdrop reload</light_purple> <reset>-> reload plugin config.

                <aqua>> <light_purple>/head [player Name]</light_purple> <reset>-> Get your own or another player's head.
                """);
        player.sendMessage(message);
    }

    private void reloadConfigAndLang(CommandSender sender) {
        HeadDrop plugin = HeadDrop.getInstance();
        if (sender instanceof Player player && !player.hasPermission("headdrop.reload")) {
            lang.noPerm(player);
            return;
        }

        try {
            plugin.getConfiguration().reload();
            plugin.getLang().reload();
            if (sender instanceof Player) {
                sender.sendMessage(MINI_MESSAGE.deserialize("<green>[HeadDrop]</green> <reset>Reloaded"));
            } else {
                plugin.getLogger().info(plugin.getLang().getString("Reload", "Plugin reloaded!"));
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to reload configurations", e);
        }
    }

    private void showLeaderboard(CommandSender sender) {
        if (!sender.hasPermission("headdrop.view.leaderboard")) {
            return;
        }

        HeadDrop plugin = HeadDrop.getInstance();
        if (!plugin.getConfiguration().getBoolean("Database.Enable")) {
            plugin.getLogger().severe("Enable database in config.yml to use /headdrop leaderboard!");
            if (sender instanceof Player) {
                sender.sendMessage(MINI_MESSAGE.deserialize("<red>[HeadDrop] Database is disabled. Please report this to an admin.</red>"));
            }
            return;
        }

        plugin.runAsync(() -> {
            Map<String, Integer> playerData = plugin.getDatabase().getPlayerData();
            List<Map.Entry<String, Integer>> sortedData = new ArrayList<>(playerData.entrySet());
            sortedData.sort(Map.Entry.comparingByValue(Comparator.reverseOrder()));

            List<Component> lines = new ArrayList<>(13);
            lines.add(MINI_MESSAGE.deserialize("<gold><bold>=-=-= Top Head Hunters =-=-=</bold></gold>"));
            lines.add(MINI_MESSAGE.deserialize("<gray>----------------------------</gray>"));
            for (int i = 0; i < Math.min(sortedData.size(), 10); i++) {
                Map.Entry<String, Integer> entry = sortedData.get(i);
                lines.add(MINI_MESSAGE.deserialize(
                        "<aqua>#%d</aqua> <yellow>%s</yellow> - <green>%d</green> <gold>Head(s)</gold>"
                                .formatted(i + 1, entry.getKey(), entry.getValue())));
            }
            lines.add(MINI_MESSAGE.deserialize("<gray>----------------------------</gray>"));

            if (sender instanceof Player player) {
                plugin.runForPlayer(player, () -> lines.forEach(player::sendMessage));
            } else {
                lines.forEach(sender::sendMessage);
            }
        });
    }

    private void generateDebugFile(CommandSender sender) {
        if (!(sender instanceof ConsoleCommandSender)) return;

        HeadDrop plugin = HeadDrop.getInstance();
        File debugFile = new File(plugin.getDataFolder(), "debug.txt");
        try (FileWriter writer = new FileWriter(debugFile, false)) {
            var config = plugin.getConfiguration();
            writer.write("Server Name: " + Bukkit.getServer().getName() + "\n");
            writer.write("Server Version: " + Bukkit.getServer().getVersion() + "\n");
            writer.write("Plugin Version: " + plugin.getPluginMeta().getVersion() + "\n");
            writer.write("Java Version: " + System.getProperty("java.version") + "\n");
            writer.write("Operating System: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + "\n\n");
            writer.write("Require-Killer-Player: " + config.getBoolean("Config.Require-Killer-Player") + "\n");
            writer.write("Enable-Looting: " + config.getBoolean("Config.Enable-Looting") + "\n");
            writer.write("Enable-Perm-Chance: " + config.getBoolean("Config.Enable-Perm-Chance") + "\n");
            writer.write("Database: " + config.getBoolean("Database.Online") + "\n");
            writer.write("Premium: " + plugin.getClass().getSimpleName().contains("Premium") + "\n");
            plugin.getLogger().info("[HeadDrop-Debug] debug.txt file created!");
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to generate debug.txt", e);
        }
    }

    private void openGUI(CommandSender sender) {
        if (sender instanceof Player player) {
            if (player.hasPermission("headdrop.gui.view")) {
                HeadDrop.getInstance().openHeadGUI(player);
            } else {
                lang.noPerm(player);
            }
        } else {
            lang.pcmd();
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (cmd.getName().equalsIgnoreCase("headdrop") && args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> completions = new ArrayList<>(4);
            if ("help".startsWith(prefix)) completions.add("help");
            if (sender.hasPermission("headdrop.reload") && "reload".startsWith(prefix)) completions.add("reload");
            if (sender.hasPermission("headdrop.view.leaderboard") && "leaderboard".startsWith(prefix)) completions.add("leaderboard");
            if (sender.hasPermission("headdrop.gui.view") && "gui".startsWith(prefix)) completions.add("gui");
            return completions;
        }
        return Collections.emptyList();
    }
}
