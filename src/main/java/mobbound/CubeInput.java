package mobbound;

import java.lang.reflect.Method;

// The enclosing NMS type exposes this nested controller as protected in Java.
final class CubeInput {
  private static final Method direction, movement;

  static {
    try {
      Class<?> type =
          Class.forName(
              "net.minecraft.world.entity.monster.cubemob.AbstractCubeMob$CubeMobMoveControl");
      direction = type.getMethod("setDirection", float.class, boolean.class);
      movement = type.getMethod("setWantedMovement", double.class);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  static void direct(Object control, float yaw, boolean aggressive) {
    invoke(direction, control, yaw, aggressive);
  }

  static void move(Object control, double speed) {
    invoke(movement, control, speed);
  }

  private static void invoke(Method method, Object control, Object... values) {
    try {
      method.invoke(control, values);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
