package mobbound;

import org.bukkit.configuration.file.YamlConfiguration;

final class Settings {
  static void validate(
      YamlConfiguration config,
      YamlConfiguration mobs,
      YamlConfiguration abilities,
      YamlConfiguration relations) {
    Rules.Mode.valueOf(config.getString("possession.mode", "ALL"));
    Rules.Game.valueOf(config.getString("game.default-mode", "NATURAL_POSSESSION"));
    Rules.Role.valueOf(config.getString("roles.default-op-role", "HUMAN"));
    Rules.Role.valueOf(config.getString("roles.default-player-role", "MOB"));
    number(config, "possession.cooldown.default-seconds", 0, 31536000);
    number(config, "possession.combat-lock-seconds", 0, 86400);
    number(config, "performance.maximum-controlled-mobs", 1, 10000);
    number(config, "possession.possession-radius", 1, 96);
    number(config, "game.lives", 0, Integer.MAX_VALUE);
    for (String k : config.getKeys(true))
      if (k.startsWith("animals.") && !config.isBoolean(k))
        throw new IllegalArgumentException(k + " должен иметь значение true или false");
    for (String type : mobs.getKeys(false)) {
      String key = type + ".speed";
      if (mobs.contains(key)) {
        double n = mobs.getDouble(key, Double.NaN);
        if (!Double.isFinite(n) || n < 0.05 || n > 1)
          throw new IllegalArgumentException(key + " вне 0.05–1");
      }
    }
    for (String key : abilities.getKeys(true))
      if (key.startsWith("recovery.")) number(abilities, key, 0, 72000);
    for (String key : relations.getKeys(true)) {
      if (relations.isConfigurationSection(key)) continue;
      String rule = relations.getString(key, "");
      if (!key.matches("[A-Z_]+[.][A-Z_]+")
          || !("deny".equalsIgnoreCase(rule) || "allow".equalsIgnoreCase(rule)))
        throw new IllegalArgumentException(
            "relationships.yml · " + key + " — ожидается ВИД.ЦЕЛЬ и allow/deny");
    }
  }

  private static void number(YamlConfiguration config, String path, int min, int max) {
    if (!config.contains(path)) return;
    if (!config.isInt(path) || config.getInt(path) < min || config.getInt(path) > max)
      throw new IllegalArgumentException(path + " вне диапазона " + min + "–" + max);
  }
}
