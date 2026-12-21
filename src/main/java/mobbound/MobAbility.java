package mobbound;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import org.bukkit.*;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.entity.*;

interface MobAbility {
  String activate(Drive d);

  static boolean ranged(Mob m) {
    return m instanceof AbstractSkeleton
            && (m.getEquipment().getItemInMainHand().getType() == Material.BOW
                || m.getEquipment().getItemInOffHand().getType() == Material.BOW)
        || m instanceof Shulker
        || m instanceof Blaze
        || m instanceof Ghast
        || m instanceof Witch
        || m instanceof Guardian
        || m instanceof Pillager
        || m instanceof Evoker
        || m instanceof Llama
        || m instanceof Snowman
        || m instanceof Drowned
            && m.getEquipment().getItemInMainHand().getType() == Material.TRIDENT
        || m instanceof Breeze
        || m instanceof Wither
        || m instanceof Piglin;
  }

  static String describe(Mob m) {
    if (m instanceof Creeper c)
      return "Swell " + c.getFuseTicks() + "/" + c.getMaxFuseTicks() + (c.isPowered() ? " ⚡" : "");
    if (m instanceof Enderman e)
      return "Teleport · "
          + (e.getCarriedBlock() == null ? "∅" : e.getCarriedBlock().getMaterial());
    if (m instanceof AbstractCubeMob c) return "Contact · ×" + c.getSize();
    if (m instanceof Bee b && b.hasStung()) return "Spent";
    if (ranged(m)) return "Native ranged";
    return melee(m) ? "Melee" : "Natural";
  }

  static String hint(Mob m) {
    if (m instanceof Creeper)
      return "ЛКМ по цели ближе 3 блоков · /mob cancel до взрыва. Внешний огонь не отменяется.";
    if (m instanceof Enderman)
      return "ЛКМ — удар. /mob use — телепорт при опасности. /mob block — запросить подбор или"
          + " установку по правилам мира.";
    if (m instanceof AbstractSkeleton && ranged(m))
      return "ЛКМ — натяжение лука 20 тиков. Сохраняйте видимость цели. /mob cancel — отмена.";
    if (m instanceof Shulker)
      return "ЛКМ — выстрел с места по цели ближе 20 блоков. /mob cancel — закрыться.";
    if (m instanceof Ghast) return "ЛКМ — подготовка огненного шара. /mob cancel — отмена.";
    if (m instanceof SulfurCube)
      return "Движение прыжками. Содержимое влияет на движение и контакт.";
    if (m instanceof AbstractCubeMob || m instanceof PufferFish)
      return "Контакт определяется игрой. Ручного удара нет.";
    if (m instanceof Sheep) return "Shift — уступить управление ИИ для выпаса.";
    if (m instanceof Bee b && b.hasStung()) return "Жало уже использовано.";
    if (ranged(m)) return "ЛКМ — запросить штатную атаку по цели, выбранной игрой.";
    if (melee(m)) return "ЛКМ — ближняя атака в пределах хитбокса по допустимой цели.";
    return "Ручной атаки нет. Взаимодействия выполняются по правилам игры.";
  }

  static boolean melee(Mob m) {
    return !ranged(m)
        && (m instanceof Zombie
            || m instanceof IronGolem
            || m instanceof Spider
            || m instanceof Enderman
            || m instanceof Wolf
            || m instanceof Bee
            || m instanceof Fox
            || m instanceof Cat
            || m instanceof Ocelot
            || m instanceof AbstractSkeleton
            || m instanceof Endermite
            || m instanceof Silverfish
            || m instanceof Vindicator);
  }
}

final class NativeAttack implements MobAbility {
  final MobBoundPlugin plugin;

  NativeAttack(MobBoundPlugin plugin) {
    this.plugin = plugin;
  }

  public String activate(Drive d) {
    Mob m = d.mob;
    if (d.forced() || d.busy()) return "Управление временно занято";
    boolean ranged = MobAbility.ranged(m);
    if ((ranged || m instanceof Creeper) && !plugin.flag("abilities.enable-special-abilities"))
      return "Способности отключены";
    if (!ranged && !MobAbility.melee(m) && !(m instanceof Creeper))
      return "Только естественные действия";
    Location eye =
        m.getEyeLocation()
            .setDirection(
                new Location(m.getWorld(), 0, 0, 0, d.input.view.yaw(), d.input.view.pitch())
                    .getDirection());
    var hit =
        m.getWorld()
            .rayTrace(
                eye,
                eye.getDirection(),
                ranged ? 64 : 7,
                FluidCollisionMode.NEVER,
                true,
                0,
                e ->
                    e instanceof LivingEntity
                        && !e.equals(m)
                        && !(e instanceof Player p && p.getGameMode() == GameMode.SPECTATOR));
    if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target))
      return "Нет цели в прицеле";
    var check =
        plugin.relationships.canAttack(
            m, target, new AttackContext(MobAbility.melee(m), false, false, d.lock));
    if (!check.allowed()) return check.reason();
    if (!target.equals(m.getTarget())) m.setTarget(target);
    if (!target.equals(m.getTarget())) return "Смена цели отменена";
    if (m instanceof Creeper && m.getLocation().distanceSquared(target.getLocation()) >= 9)
      return "Нужно подойти ближе";
    int interval = Math.clamp(plugin.abilities.getInt("recovery." + m.getType(), 0), 0, 72000);
    if (m instanceof Creeper) return AttackSequence.Fuse.begin(d, target, interval);
    if (ranged && m instanceof AbstractSkeleton)
      return AttackSequence.Draw.begin(d, target, interval);
    if (m instanceof Shulker && m.getLocation().distanceSquared(target.getLocation()) >= 400)
      return "Цель дальше 20 блоков";
    if (m instanceof Shulker || m instanceof Ghast)
      return AttackSequence.Volley.begin(d, target, interval);
    if (ranged) {
      // Release MOVE/LOOK to the original attack goal, which owns preparation, projectiles and
      // accuracy.
      d.aim = target.getUniqueId();
      d.action = m instanceof Blaze ? 85 : 65;
      d.lock = d.action + Math.max(interval, 60);
      return "▶ " + MobAbility.describe(m);
    }
    d.lock = Math.max(20, plugin.abilities.getInt("recovery." + m.getType(), 20));
    d.handle.swing(InteractionHand.MAIN_HAND);
    boolean ok;
    d.striking = true;
    try {
      ok =
          d.handle.doHurtTarget(
              (ServerLevel) d.handle.level(), ((CraftLivingEntity) target).getHandle());
    } finally {
      d.striking = false;
    }
    return ok ? "✓" : "Удар не прошёл";
  }
}

final class Special implements MobAbility {
  final MobBoundPlugin plugin;

  Special(MobBoundPlugin plugin) {
    this.plugin = plugin;
  }

  public String activate(Drive d) {
    if (!plugin.flag("abilities.enable-special-abilities")) return "Отключено";
    if (d.sequence != null) {
      AttackSequence.cancel(d);
      return "Отмена";
    }
    if (d.mob instanceof Enderman e) {
      if (d.lock > 0 || d.forced()) return "Недоступно";
      if (!(e.isInWater() || e.isInRain()) && e.getFireTicks() <= 0 && e.getNoDamageTicks() <= 0)
        return "Нет опасности";
      d.lock = Math.max(40, plugin.abilities.getInt("recovery.ENDERMAN", 40));
      return e.teleport() ? "✓" : "Нет подходящего места";
    }
    return plugin.attack.activate(d);
  }
}
