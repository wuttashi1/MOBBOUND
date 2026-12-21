package mobbound;

import java.util.*;
import net.minecraft.world.entity.ai.goal.Goal;
import org.bukkit.Input;
import org.bukkit.craftbukkit.entity.CraftMob;
import org.bukkit.entity.*;

final class Drive extends Goal {
  final Mob mob;
  final Player player;
  final net.minecraft.world.entity.Mob handle;
  final InputBridge input;
  int action, lock, message, jump;
  UUID aim;
  ReservedGoal reserved;
  BlockRequest blocks;
  AttackSequence sequence;

  void install() {
    var selector = handle.getGoalSelector();
    if (mob instanceof Enderman e) blocks = new BlockRequest(selector, e);
    if (mob instanceof Creeper)
      reserved =
          ReservedGoal.take(
              selector, g -> g instanceof net.minecraft.world.entity.ai.goal.SwellGoal);
    if (mob instanceof Ghast)
      reserved =
          ReservedGoal.take(
              selector,
              g ->
                  g.getClass()
                      .getName()
                      .equals("net.minecraft.world.entity.monster.Ghast$GhastShootFireballGoal"));
    if (mob instanceof Shulker)
      reserved =
          ReservedGoal.take(
              selector,
              g ->
                  g.getClass()
                      .getName()
                      .equals("net.minecraft.world.entity.monster.Shulker$ShulkerAttackGoal"));
    selector.addGoal(
        mob instanceof Sheep ? 5 : mob instanceof Zombie z && z.canBreakDoors() ? 1 : -100, this);
  }

  void uninstall() {
    try {
      AttackSequence.cancel(this);
    } finally {
      try {
        handle.getGoalSelector().removeGoal(this);
      } finally {
        if (reserved != null) reserved.close();
        if (blocks != null) blocks.close();
      }
    }
  }

  boolean firing;

  boolean busy() {
    return action > 0 || sequence != null;
  }

  boolean fear, released, striking, ctrl;
  long combat;
  double factor;

  Drive(Mob mob, Player player, double factor) {
    this.mob = mob;
    this.player = player;
    this.factor = factor;
    handle = ((CraftMob) mob).getHandle();
    setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    input = new InputBridge(player);
  }

  boolean forced() {
    return mob.isInsideVehicle()
        || !mob.getPassengers().isEmpty()
        || mob.isLeashed()
        || mob instanceof Sittable s && s.isSitting()
        || mob instanceof Animals a && a.isLoveMode()
        || mob.isSleeping()
        || fear
        || mob.isFrozen();
  }

  public boolean canUse() {
    if (released || action > 0 || forced()) return false;
    // Leave the native grazing and door tasks eligible while they are active.
    if (mob instanceof Sheep && player.getCurrentInput().isSneak()) return false;
    if (mob instanceof Zombie z
        && z.canBreakDoors()
        && handle.horizontalCollision
        && player.getCurrentInput().isSneak()) return false;
    return true;
  }

  public boolean canContinueToUse() {
    return canUse();
  }

  public boolean requiresUpdateEveryTick() {
    return true;
  }

  public void start() {
    handle.getNavigation().stop();
  }

  public void stop() {
    handle.getMoveControl().setWait();
  }

  void sense() {
    boolean pressed = player.getCurrentInput().isSprint() && player.getCurrentInput().isSneak();
    if (pressed && !ctrl) input.use.set(true);
    ctrl = pressed;
    fear = false;
    if (mob instanceof Creeper) {
      for (Entity e : mob.getNearbyEntities(6, 3, 6))
        if ((e instanceof Cat || e instanceof Ocelot)
            && mob.getLocation().distanceSquared(e.getLocation()) < 36
            && mob.hasLineOfSight(e)) {
          fear = true;
          break;
        }
    }
    if (blocks != null && (forced() || busy())) blocks.cancel();
    if (jump > 0) jump--;
    if (lock > 0) lock--;
    if (message > 0) message--;
    if (action > 0
        && (--action == 0
            || forced()
            || mob.getTarget() == null
            || !mob.getTarget().getUniqueId().equals(aim))) action = 0;
  }

  public void tick() {
    try {
      drive();
    } catch (RuntimeException | LinkageError error) {
      released = true;
      player
          .getServer()
          .getLogger()
          .log(java.util.logging.Level.SEVERE, "MOBBOUND movement", error);
    }
  }

  private void drive() {
    if (!canUse()) return;
    var view = input.view;
    handle.setYRot(view.yaw());
    handle.setYHeadRot(view.yaw());
    handle.setXRot(view.pitch());
    if (mob instanceof Shulker || sequence instanceof AttackSequence.Fuse) {
      handle.getNavigation().stop();
      handle.getMoveControl().setWait();
      handle.xxa = handle.zza = handle.yya = 0;
      return;
    }
    Input keys = player.getCurrentInput();
    boolean air =
        mob instanceof Phantom
            || mob instanceof Bat
            || mob instanceof Ghast
            || mob instanceof Wither
            || mob instanceof Allay
            || mob instanceof Bee
            || mob instanceof Parrot
            || mob instanceof Vex
            || mob instanceof Blaze
            || mob instanceof HappyGhast;
    boolean water =
        mob.isInWater()
            && (mob instanceof WaterMob
                || mob instanceof Guardian
                || mob instanceof Axolotl
                || mob instanceof Turtle
                || mob instanceof Drowned
                || mob instanceof AbstractNautilus);
    int f = Boolean.compare(keys.isForward(), keys.isBackward());
    int r = Boolean.compare(keys.isRight(), keys.isLeft());
    int u = air || water ? Boolean.compare(keys.isJump(), keys.isSneak()) : 0;
    double[] d = Rules.axes(view.yaw(), f, r, u);
    if (SpeciesMovement.route(this, d)) return;
    var control = handle.getMoveControl();
    if (mob instanceof AbstractCubeMob cube) {
      if (!cube.canWander()) {
        control.setWait();
        return;
      }
      CubeInput.direct(control, view.yaw() + (float) Math.toDegrees(Math.atan2(r, f)), false);
      if (f != 0 || r != 0 || keys.isJump()) CubeInput.move(control, factor);
      else control.setWait();
      return;
    }
    if (!air
        && !water
        && keys.isJump()
        && jump == 0
        && (mob.isOnGround() || mob.isInWater())
        && !(mob instanceof IronGolem
            || mob instanceof Fish
            || mob instanceof Guardian
            || mob instanceof Turtle
            || mob instanceof Camel)) {
      handle.getJumpControl().jump();
      jump = 10;
    }
    if (f == 0 && r == 0 && u == 0) {
      handle.getNavigation().stop();
      control.setWait();
      handle.xxa = handle.zza = handle.yya = 0;
      return;
    }

    double x = handle.getX() + d[0] * 2, y = handle.getY() + d[1] * 2, z = handle.getZ() + d[2] * 2;
    // Swimming controllers consult navigation.isDone() before applying thrust.
    if (water
        || mob instanceof Zombie zombie && zombie.canBreakDoors() && handle.horizontalCollision) {
      if (handle.tickCount % 4 == 0 || handle.getNavigation().isDone())
        handle.getNavigation().moveTo(x, y, z, factor);
    } else {
      handle.getNavigation().stop();
      control.setWantedPosition(x, y, z, factor);
    }
  }
}
