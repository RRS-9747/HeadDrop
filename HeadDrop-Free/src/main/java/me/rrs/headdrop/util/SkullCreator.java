package me.rrs.headdrop.util;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.rrs.headdrop.HeadDrop;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.profile.PlayerTextures;

import java.net.URI;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class SkullCreator {

	private static final Map<UUID, PlayerProfile> PROFILE_CACHE = new ConcurrentHashMap<>();
	private static volatile NamespacedKey headMarkerKey;

	private SkullCreator() {}

	public static NamespacedKey getHeadMarkerKey() {
		NamespacedKey key = headMarkerKey;
		if (key == null) {
			HeadDrop plugin = HeadDrop.getInstance();
			if (plugin != null) {
				key = new NamespacedKey(plugin, "headdrop_item");
				headMarkerKey = key;
			}
		}
		return key;
	}

	public static void markAsHeadDropItem(ItemMeta meta) {
		if (meta == null) return;
		NamespacedKey key = getHeadMarkerKey();
		if (key != null) {
			meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
		}
	}

	public static ItemStack createSkull() {
		return new ItemStack(Material.PLAYER_HEAD);
	}

	public static ItemStack createSkullWithName(String name) {
		ItemStack skull = createSkull();
		return itemWithName(skull, name);
	}

	public static ItemStack createSkullWithBase64(String base64, UUID uuid) {
		ItemStack skull = createSkull();
		return itemWithBase64(skull, base64, uuid);
	}

	public static ItemStack itemWithName(ItemStack item, String name) {
		notNull(item, "item");
		notNull(name, "name");

		SkullMeta meta = (SkullMeta) item.getItemMeta();
		meta.setOwningPlayer(Bukkit.getOfflinePlayer(name));
		markAsHeadDropItem(meta);
		item.setItemMeta(meta);

		return item;
	}

	private static PlayerProfile getOrCreateProfile(String base64, UUID uuid) {
		return PROFILE_CACHE.computeIfAbsent(uuid, id -> {
			try {
				String json = new String(Base64.getDecoder().decode(base64));
				JsonObject jsonObject = JsonParser.parseString(json).getAsJsonObject();
				String textureUrl = jsonObject.getAsJsonObject("textures")
						.getAsJsonObject("SKIN")
						.get("url").getAsString();

				PlayerProfile profile = Bukkit.createProfile(id);
				PlayerTextures textures = profile.getTextures();
				textures.setSkin(URI.create(textureUrl).toURL());
				profile.setTextures(textures);
				return profile;
			} catch (Exception e) {
				HeadDrop plugin = HeadDrop.getInstance();
				if (plugin != null) {
					plugin.getLogger().log(Level.WARNING, "Failed to decode skull texture", e);
				}
				return null;
			}
		});
	}

	private static ItemStack itemWithBase64(ItemStack item, String base64, UUID uuid) {
		notNull(item, "item");
		notNull(base64, "base64");

		if (!(item.getItemMeta() instanceof SkullMeta meta)) {
			return null;
		}

		PlayerProfile profile = getOrCreateProfile(base64, uuid);
		if (profile != null) {
			meta.setPlayerProfile(profile);
		}
		markAsHeadDropItem(meta);
		item.setItemMeta(meta);

		return item;
	}

	private static void notNull(Object o, String name) {
		if (o == null) {
			throw new NullPointerException(name + " should not be null!");
		}
	}
}