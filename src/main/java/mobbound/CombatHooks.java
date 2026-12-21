package mobbound;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.persistence.PersistentDataType;

final class CombatHooks implements Listener {
  final MobBoundPlugin plugin;
  final NamespacedKey aimedAt;

  CombatHooks(MobBoundPlugin plugin) {
    this.plugin = plugin;
    aimedAt = new NamespacedKey(plugin, "aim");
  }

  Drive drive(Entity e) {
    return plugin.bodies.get(e.getUniqueId());
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void launch(ProjectileLaunchEvent e) {
    if (!(e.getEntity().getShooter() instanceof Mob m)) return;
    Drive d = drive(m);
    if (d == null) return;
    LivingEntity t = m.getTarget();
    if (t == null
        || !(d.firing && d.sequence != null || d.action > 0)
        || !t.getUniqueId().equals(d.firing ? d.sequence.target : d.aim)
        || !plugin
            .relationships
            .canAttack(m, t, new AttackContext(false, false, false, 0))
            .allowed()) {
      e.setCancelled(true);
      return;
    }
    e.getEntity()
        .getPersistentDataContainer()
        .set(aimedAt, PersistentDataType.STRING, t.getUniqueId().toString());
    if (d.sequence instanceof AttackSequence.Volley volley) volley.launched = true;
    if (!(m instanceof Blaze || m instanceof Wither)) d.action = 0;
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void damage(EntityDamageByEntityEvent e) {
    if (!(e.getEntity() instanceof LivingEntity victim)) return;
    boolean shot = e.getDamager() instanceof Projectile;
    Entity source = e.getDamageSource().getCausingEntity();
    if (shot && e.getCause() == DamageCause.PROJECTILE && source instanceof Mob) {
      String allowed =
          e.getDamager().getPersistentDataContainer().get(aimedAt, PersistentDataType.STRING);
      if (allowed != null && !allowed.equals(victim.getUniqueId().toString())) {
        e.setCancelled(true);
        return;
      }
    }
    if (e.getCause() == DamageCause.ENTITY_EXPLOSION || e.getCause() == DamageCause.BLOCK_EXPLOSION)
      return;
    if (!(source instanceof LivingEntity a)) return;
    Drive d = drive(a), other = drive(victim);
    if (d == null && other == null) return;
    if (!shot
        && e.getCause() != DamageCause.ENTITY_ATTACK
        && e.getCause() != DamageCause.ENTITY_SWEEP_ATTACK) return;
    if (a instanceof Player) return;
    boolean touch =
        a instanceof AbstractCubeMob || a instanceof PufferFish || a instanceof Guardian && !shot;
    if (d != null
        && !shot
        && !touch
        && !d.striking
        && !(d.action > 0 && victim.getUniqueId().equals(d.aim) && !d.forced())) {
      e.setCancelled(true);
      return;
    }
    if (!plugin
        .relationships
        .canAttack(a, victim, new AttackContext(!shot && !touch, touch, shot, 0))
        .allowed()) e.setCancelled(true);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void combat(EntityDamageEvent e) {
    if (e.getFinalDamage() <= 0) return;
    Drive victim = drive(e.getEntity());
    Entity source = e.getDamageSource().getCausingEntity();
    Drive attacker = source == null ? null : drive(source);
    long end =
        System.currentTimeMillis()
            + 1000L * plugin.getConfig().getInt("possession.combat-lock-seconds", 15);
    if (victim != null) victim.combat = end;
    if (attacker != null) attacker.combat = end;
  }
}
