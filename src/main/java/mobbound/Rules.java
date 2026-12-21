package mobbound;

import java.util.*;

final class Rules {
  enum Mode {
    ALL,
    NONE,
    PEACEFUL,
    HOSTILE
  }

  enum Game {
    SURVIVAL_HUNT,
    RANDOM_MOB,
    NATURAL_POSSESSION,
    LIMITED_LIVES,
    FREE_POSSESSION
  }

  enum Family {
    PEACEFUL,
    HOSTILE,
    NEUTRAL
  }

  enum Role {
    HUMAN,
    MOB
  }

  static final Set<String> disabled = Set.of("ENDER_DRAGON", "GIANT", "WARDEN");
  static final Set<String> neutral =
      Set.of(
          "BEE",
          "DOLPHIN",
          "ENDERMAN",
          "IRON_GOLEM",
          "LLAMA",
          "PANDA",
          "PIGLIN",
          "POLAR_BEAR",
          "TRADER_LLAMA",
          "WOLF",
          "ZOMBIFIED_PIGLIN",
          "GOAT");
  static final Set<String> hostile =
      Set.of(
          "GHAST",
          "PHANTOM",
          "SLIME",
          "MAGMA_CUBE",
          "HOGLIN",
          "SHULKER",
          "CAMEL_HUSK",
          "ZOMBIE_NAUTILUS");

  static Family family(String type, boolean monster) {
    if (neutral.contains(type)) return Family.NEUTRAL;
    return monster || hostile.contains(type) ? Family.HOSTILE : Family.PEACEFUL;
  }

  static boolean accepts(
      Mode mode,
      Family family,
      boolean neutralPeace,
      boolean neutralHostile,
      boolean denied,
      boolean exception) {
    if (denied || mode == Mode.NONE) return false;
    if (mode == Mode.ALL || exception) return true;
    if (family == Family.NEUTRAL) return mode == Mode.PEACEFUL ? neutralPeace : neutralHostile;
    return mode.name().equals(family.name());
  }

  static long seconds(String s) {
    if (!s.matches("[0-9]{1,9}[smhd]?"))
      throw new IllegalArgumentException("Например 30s, 5m, 1h, 1d или 0");
    long n = Long.parseLong(s.replaceAll("[a-z]", ""));
    long result =
        n
            * switch (s.charAt(s.length() - 1)) {
              case 'm' -> 60;
              case 'h' -> 3600;
              case 'd' -> 86400;
              default -> 1;
            };
    if (result > 31536000) throw new IllegalArgumentException("Максимум 365d");
    return result;
  }

  static long left(long deadline, long now) {
    return Math.max(0, (deadline - now + 999) / 1000);
  }

  static boolean terminal(org.bukkit.event.entity.EntityRemoveEvent.Cause cause) {
    return switch (cause) {
      case DEATH, EXPLODE, OUT_OF_WORLD -> true;
      default -> false;
    };
  }

  static boolean canBreed(boolean a, boolean b, boolean enabled, boolean both, boolean mixed) {
    if (!a && !b) return true;
    return enabled && (a && b ? both : mixed);
  }

  static boolean prey(String a, String t, boolean tame) {
    if (tame) return false;
    return switch (a) {
      case "WOLF" -> Set.of("SHEEP", "RABBIT", "FOX", "SKELETON", "STRAY", "BOGGED").contains(t);
      case "FOX", "CAT", "OCELOT" -> t.equals("CHICKEN") || t.equals("RABBIT");
      default -> false;
    };
  }

  static double[] axes(float yaw, int forward, int right, int up) {
    double r = Math.toRadians(yaw),
        norm = Math.max(1, Math.sqrt(forward * forward + right * right + up * up));
    return new double[] {
      (-Math.sin(r) * forward - Math.cos(r) * right) / norm,
      up / norm,
      (Math.cos(r) * forward - Math.sin(r) * right) / norm
    };
  }
}
