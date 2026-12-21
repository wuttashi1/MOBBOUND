package mobbound;

import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.entity.LivingEntity;

// These actions run alongside Drive. They never hand movement to a combat goal.
abstract class AttackSequence {
  final UUID target;

  AttackSequence(LivingEntity victim) {
    target = victim.getUniqueId();
  }

  abstract boolean advance(Drive d, LivingEntity victim);

  abstract void stop(Drive d);

  abstract String progress(Drive d);

  static void update(MobBoundPlugin plugin, Drive d) {
    var seq = d.sequence;
    if (seq == null) return;
    var victim = d.mob.getTarget();
    if (d.forced()
        || victim == null
        || !seq.target.equals(victim.getUniqueId())
        || !plugin
            .relationships
            .canAttack(d.mob, victim, new AttackContext(false, false, false, 0))
            .allowed()
        || !seq.advance(d, victim)) cancel(d);
  }

  static void cancel(Drive d) {
    var previous = d.sequence;
    d.sequence = null;
    if (previous != null) previous.stop(d);
  }

  static final class Fuse extends AttackSequence {
    final ReservedGoal swell;
    final net.minecraft.world.entity.monster.Creeper creeper;

    private Fuse(
        LivingEntity victim,
        net.minecraft.world.entity.monster.Creeper creeper,
        ReservedGoal reserved) {
      super(victim);
      this.creeper = creeper;
      this.swell = reserved;
    }

    static String begin(Drive d, LivingEntity victim, int recovery) {
      Fuse seq =
          new Fuse(victim, (net.minecraft.world.entity.monster.Creeper) d.handle, d.reserved);
      if (seq.creeper.isIgnited() || !seq.swell.start()) return "Подойдите к цели ближе";
      d.sequence = seq;
      d.lock = Math.max(20, recovery);

      seq.swell.tick();
      return "Запал · /mob cancel";
    }

    boolean advance(Drive d, LivingEntity victim) {
      if (creeper.isIgnited()) return false;
      return swell.tick() && creeper.getSwellDir() > 0;
    }

    void stop(Drive d) {
      swell.stop();
      if (!creeper.isIgnited()) creeper.setSwellDir(-1);
    }

    String progress(Drive d) {
      return "Запал";
    }
  }

  static final class Volley extends AttackSequence {
    int remaining;
    boolean launched;

    Volley(LivingEntity victim, int remaining) {
      super(victim);
      this.remaining = remaining;
    }

    static String begin(Drive d, LivingEntity victim, int configured) {
      boolean shell = d.mob instanceof org.bukkit.entity.Shulker;
      if (!d.reserved.start()) return "Атака недоступна";
      d.sequence = new Volley(victim, shell ? 25 : 60);
      d.lock = 20 + Math.max(configured, shell ? 200 : 60);
      return shell ? "Открытие панциря" : "Заряд";
    }

    boolean advance(Drive d, LivingEntity victim) {
      if (--remaining < 0) return false;
      d.firing = true;
      try {
        return d.reserved.tick() && !launched;
      } finally {
        d.firing = false;
      }
    }

    void stop(Drive d) {
      d.reserved.stop();
    }

    String progress(Drive d) {
      return "Подготовка";
    }
  }

  static final class Draw extends AttackSequence {
    private static final Field INTERVAL = intervalField();

    private static Field intervalField() {
      try {
        Field f = RangedBowAttackGoal.class.getDeclaredField("attackIntervalMin");
        if (!f.trySetAccessible()) throw new IllegalStateException("Cannot read bow interval");
        return f;
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    static int cooldown(RangedBowAttackGoal<?> goal, int minimum) {
      try {
        return Math.max(minimum, INTERVAL.getInt(goal));
      } catch (IllegalAccessException e) {
        throw new IllegalStateException(e);
      }
    }

    final AbstractSkeleton skeleton;
    final InteractionHand hand;
    final int recovery;
    boolean drawing = true;

    Draw(LivingEntity victim, AbstractSkeleton skeleton, InteractionHand hand, int recovery) {
      super(victim);
      this.skeleton = skeleton;
      this.hand = hand;
      this.recovery = recovery;
    }

    static String begin(Drive d, LivingEntity victim, int minimum) {
      var skeleton = (AbstractSkeleton) d.handle;
      if (skeleton.isUsingItem()) return "Руки заняты";
      var hand = ProjectileUtil.getWeaponHoldingHand(skeleton, Items.BOW);
      if (!skeleton.getItemInHand(hand).is(Items.BOW)) return "Нет лука";
      for (var entry : skeleton.getGoalSelector().getAvailableGoals()) {
        if (!(entry.getGoal() instanceof RangedBowAttackGoal<?> goal)
            || entry.isRunning()
            || !goal.canUse()) continue;
        var seq = new Draw(victim, skeleton, hand, cooldown(goal, minimum));
        skeleton.startUsingItem(hand);
        if (!skeleton.isUsingItem()) return "Натяжение отменено";
        d.sequence = seq;
        d.lock = 20 + seq.recovery;
        return "Натяжение · /mob cancel";
      }
      return "Стрельба недоступна";
    }

    boolean advance(Drive d, LivingEntity victim) {
      if (!ownsDraw()) return false;
      int ticks = skeleton.getTicksUsingItem();
      if (ticks < 20) return true;
      drawing = false;
      skeleton.stopUsingItem();
      if (d.released || !victim.equals(d.mob.getTarget())) return false;
      d.lock = Math.max(d.lock, recovery);
      d.firing = true;
      try {
        skeleton.performRangedAttack(
            ((CraftLivingEntity) victim).getHandle(), BowItem.getPowerForTime(ticks));
      } finally {
        d.firing = false;
      }
      return false;
    }

    boolean ownsDraw() {
      return drawing
          && skeleton.isUsingItem()
          && skeleton.getUsedItemHand() == hand
          && skeleton.getUseItem().is(Items.BOW)
          && skeleton.getItemInHand(hand).is(Items.BOW);
    }

    void stop(Drive d) {
      if (ownsDraw()) skeleton.stopUsingItem();
    }

    String progress(Drive d) {
      return "Лук " + skeleton.getTicksUsingItem() + "/20";
    }
  }
}
