package mobbound;

import static mobbound.Rules.*;

import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Input;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftInput;

public final class Checks {
  static int count;

  static void check(boolean value) {
    if (!value) throw new AssertionError("case " + (count + 1));
    count++;
  }

  public static void main(String[] args) throws Exception {
    check(seconds("30s") == 30);
    check(seconds("5m") == 300);
    check(seconds("1h") == 3600);
    check(seconds("1d") == 86400);
    check(seconds("0") == 0);
    for (String bad : List.of("-1", "1.5m", "abc", "999999999d", "2w", "")) {
      try {
        seconds(bad);
        throw new AssertionError(bad);
      } catch (IllegalArgumentException ok) {
        count++;
      }
    }
    long now = 1700000000000L;
    YamlConfiguration y = new YamlConfiguration();
    String key = "players." + UUID.randomUUID() + ".until";
    y.set(key, now + seconds("5m") * 1000);
    YamlConfiguration z = new YamlConfiguration();
    z.loadFromString(y.saveToString());
    long end = z.getLong(key);
    check(left(end, now + 60000) == 240);
    check(left(end, now + 299999) == 1);
    check(left(end, now + 300000) == 0);
    for (Mode mode : Mode.values())
      for (Family family : Family.values()) {
        check(!accepts(mode, family, true, false, true, true));
        check(accepts(mode, family, true, false, false, true) == (mode != Mode.NONE));
        boolean allowed =
            mode == Mode.ALL
                || mode == Mode.PEACEFUL && family != Family.HOSTILE
                || mode == Mode.HOSTILE && family == Family.HOSTILE;
        check(accepts(mode, family, true, false, false, false) == allowed);
      }
    check(family("ZOMBIE", true) == Family.HOSTILE);
    check(family("COW", false) == Family.PEACEFUL);
    check(family("WOLF", false) == Family.NEUTRAL);
    check(family("GHAST", false) == Family.HOSTILE);
    check(prey("WOLF", "SHEEP", false));
    check(!prey("WOLF", "SHEEP", true));
    check(!prey("SHEEP", "WOLF", false));
    check(!prey("SHEEP", "SHEEP", false));
    check(prey("FOX", "CHICKEN", false));
    check(prey("CAT", "RABBIT", false));
    check(!prey("CAT", "RABBIT", true));
    check(!prey("ZOMBIE", "ZOMBIE", false));
    for (int x = -1; x <= 1; x++)
      for (int u = -1; u <= 1; u++)
        for (int f = -1; f <= 1; f++) {
          var v = axes(37, f, x, u);
          check(Arrays.stream(v).map(i -> i * i).sum() <= 1.000001);
        }
    check(axes(0, 1, 0, 0)[2] == 1);
    check(axes(90, 1, 0, 0)[0] == -1);
    for (var path : Files.list(Path.of("src/main/resources")).toList()) {
      var config = new YamlConfiguration();
      config.load(path.toFile());
      check(config.getKeys(true) != null);
    }
    var keys = new CraftInput(new Input(true, false, false, true, true, false, true));
    check(
        keys.isForward() && keys.isRight() && keys.isJump() && keys.isSprint() && !keys.isSneak());
    Class.forName("mobbound.CubeInput");
    for (String s :
        List.of(
            "Drive",
            "InputBridge",
            "MobBoundPlugin",
            "NativeAttack",
            "AdminMenu",
            "Commands",
            "CombatHooks"))
      check(
          Class.forName("mobbound." + s, false, Checks.class.getClassLoader())
                  .getDeclaredMethods()
                  .length
              > 0);
    Class.forName("mobbound.SpeciesMovement");
    PacketInput input = new PacketInput();
    EmbeddedChannel channel = new EmbeddedChannel(input);
    for (OptionalInt id : List.of(OptionalInt.empty(), OptionalInt.of(17))) {
      var action = new ServerboundSpectatorActionPacket(id);
      channel.writeInbound(action);
      check(input.attack.getAndSet(false) && channel.readInbound() == action);
    }
    var rot = new ServerboundMovePlayerPacket.Rot(18, 30, false, false);
    channel.writeInbound(rot);
    check(input.view.yaw() == 18 && input.view.pitch() == 30 && channel.readInbound() == rot);
    channel.writeInbound(new ServerboundMovePlayerPacket.Rot(Float.NaN, 35, false, false));
    check(input.view.yaw() == 18);
    channel.writeInbound(
        new ServerboundUseItemPacket(net.minecraft.world.InteractionHand.MAIN_HAND, 1, 1, 1));
    check(input.use.get());
    channel.finishAndReleaseAll();
    try (var stream = Files.newInputStream(Path.of("src/main/resources/plugin.yml"))) {
      var desc = new org.bukkit.plugin.PluginDescriptionFile(stream);
      check("26.2".equals(desc.getAPIVersion()));
      check(desc.getMain().equals(MobBoundPlugin.class.getName()));
      check(desc.getCommands().keySet().equals(Set.of("mob", "mobadmin")));
    }
    selector();
    goalLifecycle();
    blockSelector();
    for (var reason : org.bukkit.event.entity.EntityRemoveEvent.Cause.values())
      check(terminal(reason) == Set.of("DEATH", "OUT_OF_WORLD", "EXPLODE").contains(reason.name()));
    camera();
    settings();
    var bow =
        new RangedBowAttackGoal<net.minecraft.world.entity.monster.skeleton.AbstractSkeleton>(
            null, 1, 40, 15);
    check(AttackSequence.Draw.cooldown(bow, 10) == 40);
    bow.setMinAttackInterval(20);
    check(AttackSequence.Draw.cooldown(bow, 0) == 20);
    check(AttackSequence.Draw.cooldown(bow, 60) == 60);
    check(!disabled.contains("SHULKER"));
    check(family("SHULKER", false) == Family.HOSTILE);
    for (String name : List.of("Ghast$GhastShootFireballGoal", "Shulker$ShulkerAttackGoal"))
      check(
          Goal.class.isAssignableFrom(
              Class.forName(
                  "net.minecraft.world.entity.monster." + name,
                  false,
                  Checks.class.getClassLoader())));
    for (int bits = 0; bits < 32; bits++) {
      boolean a = (bits & 1) != 0, b = (bits & 2) != 0;
      boolean actual = canBreed(a, b, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0);
      switch (bits & 3) {
        case 0 -> check(actual);
        case 1, 2 -> check(actual == ((bits & 20) == 20));
        case 3 -> check(actual == ((bits & 12) == 12));
      }
    }
    System.out.println("PASS " + count + " offline checks");
  }

  static void camera() {
    var real = new net.minecraft.world.entity.player.Abilities();
    real.flying = real.mayfly = real.invulnerable = true;
    real.setFlyingSpeed(.14f);
    real.setWalkingSpeed(.07f);
    var packet = InputBridge.stationary(real);
    check(packet.getFlyingSpeed() == 0);
    check(packet.getWalkingSpeed() == real.getWalkingSpeed());
    check(
        packet.isFlying() && packet.canFly() && packet.isInvulnerable() && !packet.canInstabuild());
    check(real.getFlyingSpeed() == .14f);
  }

  static void settings() throws Exception {
    var all = new ArrayList<YamlConfiguration>();
    for (var file : List.of("config", "mobs", "abilities", "relationships")) {
      var y = new YamlConfiguration();
      y.load(Path.of("src/main/resources/" + file + ".yml").toFile());
      all.add(y);
    }
    Runnable validate = () -> Settings.validate(all.get(0), all.get(1), all.get(2), all.get(3));
    validate.run();
    record Invalid(int file, String key, Object value) {}
    for (var bad :
        List.of(
            new Invalid(0, "game.lives", -1),
            new Invalid(0, "game.default-mode", "ABC"),
            new Invalid(0, "roles.default-player-role", "UNKNOWN"),
            new Invalid(0, "animals.allow-riding", "false"),
            new Invalid(0, "possession.mode", "OFF"),
            new Invalid(1, "COW.speed", 1.01),
            new Invalid(1, "COW.speed", Double.NaN),
            new Invalid(2, "recovery.WITCH", -2),
            new Invalid(3, "FOX.COW", "typo"))) {
      var y = all.get(bad.file());
      Object saved = y.get(bad.key());
      y.set(bad.key(), bad.value());
      try {
        validate.run();
        throw new AssertionError(bad);
      } catch (IllegalArgumentException expected) {
        count++;
      }
      y.set(bad.key(), saved);
      validate.run();
    }
  }

  static void blockSelector() throws Exception {
    for (String name : List.of("Take", "Leave"))
      check(
          Goal.class.isAssignableFrom(
              Class.forName(
                  "net.minecraft.world.entity.monster.EnderMan$Enderman" + name + "BlockGoal",
                  false,
                  Checks.class.getClassLoader())));
    class BlockTask extends Goal {
      int attempts, changes;

      public boolean canUse() {
        return ++attempts % 3 == 0;
      }

      public void tick() {
        changes++;
      }
    }
    var selector = new GoalSelector();
    var nativeGoal = new BlockTask();
    selector.addGoal(10, nativeGoal);
    var request = new java.util.concurrent.atomic.AtomicBoolean();
    var gate =
        new BlockRequest.Gated(
            selector, selector.getAvailableGoals().iterator().next(), request::get);
    for (int i = 0; i < 20; i++) selector.tick();
    check(nativeGoal.attempts == 0);
    request.set(true);
    selector.tick();
    selector.tick();
    check(nativeGoal.attempts == 2 && nativeGoal.changes == 0);
    selector.tick();
    check(nativeGoal.changes == 1);
    request.set(false);
    selector.tick();
    check(nativeGoal.changes == 1 && nativeGoal.attempts == 3);
    gate.close();
    gate.close();
    check(
        selector.getAvailableGoals().size() == 1
            && selector.getAvailableGoals().iterator().next().getGoal() == nativeGoal);
    selector.tick();
    check(nativeGoal.attempts == 4);
  }

  static void goalLifecycle() {
    class Ability extends Goal {
      int starts, stops, ticks;
      boolean permitted = true;

      Ability() {
        setFlags(EnumSet.of(Flag.MOVE));
      }

      public boolean canUse() {
        return permitted;
      }

      public void start() {
        starts++;
      }

      public void stop() {
        stops++;
      }

      public void tick() {
        ticks++;
      }
    }
    GoalSelector selector = new GoalSelector();
    Ability skill = new Ability();
    selector.addGoal(3, skill);
    selector.tick();
    check(skill.starts == 1 && skill.ticks == 1);
    var held = ReservedGoal.take(selector, g -> g == skill);
    check(skill.stops == 1);
    for (int i = 0; i < 20; i++) selector.tick();
    check(skill.ticks == 1 && !running(selector, skill));
    check(held.start() && !held.start());
    check(held.tick() && skill.ticks == 2);
    skill.permitted = false;
    check(!held.tick());
    held.stop();
    held.stop();
    check(!held.start() && skill.stops == 2);
    skill.permitted = true;
    check(held.start());
    held.close();
    held.close();
    check(skill.stops == 3 && !held.start());
    check(
        selector.getAvailableGoals().size() == 1
            && selector.getAvailableGoals().iterator().next().getPriority() == 3);
    selector.tick();
    check(running(selector, skill) && skill.starts == 4);
  }

  static void selector() {
    class Task extends Goal {
      boolean active = true;

      Task(Flag f) {
        setFlags(EnumSet.of(f));
      }

      public boolean canUse() {
        return active;
      }
    }
    GoalSelector selector = new GoalSelector();
    Task ai = new Task(Goal.Flag.MOVE),
        pilot = new Task(Goal.Flag.MOVE),
        target = new Task(Goal.Flag.TARGET);
    selector.addGoal(2, ai);
    selector.addGoal(1, target);
    selector.tick();
    check(running(selector, ai));
    selector.addGoal(-100, pilot);
    selector.tick();
    check(running(selector, pilot) && !running(selector, ai) && running(selector, target));
    pilot.active = false;
    selector.tick();
    check(running(selector, ai));
    pilot.active = true;
    selector.tick();
    check(running(selector, pilot));
    selector.removeGoal(pilot);
    selector.tick();
    check(running(selector, ai) && !running(selector, pilot));
  }

  static boolean running(GoalSelector selector, Goal goal) {
    return selector.getAvailableGoals().stream()
        .anyMatch(g -> g.getGoal() == goal && g.isRunning());
  }
}
