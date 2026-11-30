package me.rrs.headdrop.hook;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import me.rrs.headdrop.HeadDrop;
import org.bukkit.Location;

public class WorldGuardSupport {

    private static StateFlag HEADDROP_FLAG;

    public WorldGuardSupport() {
        FlagRegistry registry = WorldGuard.getInstance().getFlagRegistry();
        try {
            StateFlag flag = new StateFlag("HeadDrop", false);
            registry.register(flag);
            HEADDROP_FLAG = flag;
            HeadDrop.getInstance().getLogger().info("Hooked into WorldGuard!");
        } catch (FlagConflictException e) {
            Flag<?> existing = registry.get("HeadDrop");
            if (existing instanceof StateFlag stateFlag) {
                HEADDROP_FLAG = stateFlag;
            }
        }
    }

    public static boolean canDrop(Location loc) {
        if (HEADDROP_FLAG == null || loc == null || loc.getWorld() == null) {
            return true;
        }
        RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
        ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));
        return set.getRegions().isEmpty() || set.testState(null, HEADDROP_FLAG);
    }
}
