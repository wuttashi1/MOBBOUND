package mobbound;

import java.util.*;
import org.bukkit.*;
import org.bukkit.craftbukkit.entity.*;
import org.bukkit.entity.*;

record AttackDecision(boolean allowed, String reason) {
  static AttackDecision deny(String reason) {
    return new AttackDecision(false, reason);
  }

  static AttackDecision yes() {
    return new AttackDecision(true, "OK");
  }
}

record AttackContext(boolean melee, boolean contact, boolean impact, int cooldown) {}

final class MobRelationshipManager {
  final MobBoundPlugin plugin;

  MobRelationshipManager(MobBoundPlugin plugin) {
    this.plugin = plugin;
  }

  AttackDecision canAttack(LivingEntity attacker, LivingEntity target, AttackContext ctx) {
    if (!(attacker instanceof Mob m)
        || !m.isValid()
        || !target.isValid()
        || m.equals(target)
        || target.getWorld() != m.getWorld()
        || target.isInvulnerable()
        || target instanceof Player p
            && (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE))
      return AttackDecision.deny("Недоступная цель");
    boolean owned = plugin.bodies.containsKey(m.getUniqueId());
    boolean other = plugin.bodies.containsKey(target.getUniqueId());
    String key =
        !owned
            ? "natural-mob-vs-player-mob"
            : other
                ? "player-mob-vs-player-mob"
                : target instanceof Player ? "player-mob-vs-human" : "player-mob-vs-natural-mob";
    if (plugin.flag("relationships.enabled") && !plugin.flag("relationships." + key))
      return AttackDecision.deny("Этот тип боя отключён");
    String rule =
        plugin.flag("relationships.allow-custom-relationship-overrides")
            ? plugin.relations.getString(m.getType() + "." + target.getType(), "")
            : "";
    if (rule.equalsIgnoreCase("deny")) return AttackDecision.deny("Запрет в relationships.yml");
    if (!owned) return AttackDecision.yes();
    var n = ((CraftMob) m).getHandle();
    var t = ((CraftLivingEntity) target).getHandle();
    if (n.isAlliedTo(t)
        || m instanceof Tameable a
            && (target.getUniqueId().equals(a.getOwnerUniqueId())
                || a.getOwnerUniqueId() != null
                    && target instanceof Tameable b
                    && a.getOwnerUniqueId().equals(b.getOwnerUniqueId())))
      return AttackDecision.deny("Союзник или владелец");
    if (ctx.contact()) return AttackDecision.yes();
    if (ctx.cooldown() > 0) return AttackDecision.deny("Перезарядка");
    if (!n.canAttack(t)
        || m instanceof Bee b && b.hasStung()
        || m instanceof Sittable s && s.isSitting()
        || m instanceof Animals a && !a.isAdult() && !(m instanceof Hoglin))
      return AttackDecision.deny("Состояние не допускает атаку");
    boolean prey =
        Rules.prey(
            m.getType().name(), target.getType().name(), m instanceof Tameable a && a.isTamed());
    if (!target.equals(m.getTarget()) && !prey && !rule.equalsIgnoreCase("allow"))
      return AttackDecision.deny("Моб не выбрал эту цель");
    if (!ctx.impact() && !m.hasLineOfSight(target))
      return AttackDecision.deny("Нет прямой видимости");
    if (ctx.melee() && !n.isWithinMeleeAttackRange(t))
      return AttackDecision.deny("Вне досягаемости");
    return AttackDecision.yes();
  }
}
