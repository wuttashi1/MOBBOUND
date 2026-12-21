package mobbound;

import io.papermc.paper.event.entity.EntityFertilizeEggEvent;
import org.bukkit.Material;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;

final class AnimalHooks implements Listener {
  private final MobBoundPlugin plugin;

  AnimalHooks(MobBoundPlugin plugin) {
    this.plugin = plugin;
  }

  boolean controlled(Entity e) {
    return plugin.bodies.containsKey(e.getUniqueId());
  }

  boolean enabled(String path) {
    return plugin.getConfig().getBoolean("animals." + path, true);
  }

  boolean pair(Entity a, Entity b) {
    return Rules.canBreed(
        controlled(a),
        controlled(b),
        enabled("allow-breeding"),
        enabled("allow-player-player-breeding"),
        enabled("allow-player-natural-breeding"));
  }

  @EventHandler(ignoreCancelled = true)
  public void love(EntityEnterLoveModeEvent e) {
    if (controlled(e.getEntity()) && !enabled("allow-breeding")) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void breed(EntityBreedEvent e) {
    if (!pair(e.getMother(), e.getFather())) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void eggs(EntityFertilizeEggEvent e) {
    if (!pair(e.getMother(), e.getFather())) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void tame(EntityTameEvent e) {
    if (controlled(e.getEntity()) && !enabled("allow-taming")) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void mount(EntityMountEvent e) {
    if (e.getEntity() instanceof Player && controlled(e.getMount()) && !enabled("allow-riding"))
      e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void leash(PlayerLeashEntityEvent e) {
    if (controlled(e.getEntity()) && !enabled("allow-leashes")) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void shear(PlayerShearEntityEvent e) {
    if (controlled(e.getEntity()) && !enabled("allow-shearing")) e.setCancelled(true);
  }

  @EventHandler(ignoreCancelled = true)
  public void interact(PlayerInteractEntityEvent e) {
    Entity target = e.getRightClicked();
    if (!controlled(target)) return;
    var item = e.getPlayer().getInventory().getItem(e.getHand()).getType();
    if (!enabled("allow-milking")
        && (item == Material.BUCKET && (target instanceof AbstractCow || target instanceof Goat)
            || item == Material.BOWL && target instanceof MushroomCow)) e.setCancelled(true);
  }
}
