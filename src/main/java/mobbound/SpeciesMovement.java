package mobbound;

import java.lang.reflect.Field;
import net.minecraft.world.phys.Vec3;
import org.bukkit.entity.*;

// Preserve native acceleration, collision and animation. Only set the objective used by each
// controller.
final class SpeciesMovement {
  static final Field SQUID =
      field(net.minecraft.world.entity.animal.squid.Squid.class, "movementVector");
  static final Field PHANTOM =
      field(net.minecraft.world.entity.monster.Phantom.class, "moveTargetPoint");

  private static Field field(Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      if (field.getType() != Vec3.class || !field.trySetAccessible())
        throw new IllegalStateException(name);
      return field;
    } catch (NoSuchFieldException e) {
      throw new IllegalStateException(e);
    }
  }

  static boolean route(Drive drive, double[] axes) {
    Mob mob = drive.mob;
    var n = drive.handle;
    double x = axes[0], y = axes[1], z = axes[2];
    try {
      if (mob instanceof Squid) {
        if (mob.isInWater()) SQUID.set(n, new Vec3(x * .2, y * .1, z * .2).scale(drive.factor));
        return true;
      }
      if (mob instanceof Bat bat) {
        if (bat.isAwake() && (x != 0 || y != 0 || z != 0))
          bat.setTargetLocation(bat.getLocation().add(x * 4, y * 2, z * 4));
        return true;
      }
      if (mob instanceof Phantom) {
        if (x != 0 || y != 0 || z != 0) PHANTOM.set(n, n.position().add(8 * x, 8 * y, 8 * z));
        return true;
      }
      return false;
    } catch (IllegalAccessException ex) {
      throw new IllegalStateException(ex);
    }
  }
}
