package mobbound;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.*;
import org.bukkit.entity.Enderman;

// The native selector still decides when to try. Each request ends on the
// first successful change of carried-block state, not the first random roll.
final class BlockRequest implements AutoCloseable {
  private final GoalSelector selector;
  private final Enderman enderman;
  private final Gated take, place;
  private boolean requested, initial;

  BlockRequest(GoalSelector selector, Enderman e) {
    this.selector = selector;
    enderman = e;
    take = new Gated(selector, find("Take"), () -> active() && !initial);
    try {
      place = new Gated(selector, find("Leave"), () -> active() && initial);
    } catch (RuntimeException | LinkageError failure) {
      take.close();
      throw failure;
    }
  }

  private WrappedGoal find(String action) {
    String name = "net.minecraft.world.entity.monster.EnderMan$Enderman" + action + "BlockGoal";
    return selector.getAvailableGoals().stream()
        .filter(g -> g.getGoal().getClass().getName().equals(name))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException(name));
  }

  boolean active() {
    if (requested && initial != (enderman.getCarriedBlock() != null)) requested = false;
    return requested;
  }

  String request() {
    if (!active()) {
      initial = enderman.getCarriedBlock() != null;
      requested = true;
    }
    return initial ? "Ожидание установки" : "Ожидание подбора";
  }

  void cancel() {
    requested = false;
  }

  public void close() {
    cancel();
    try {
      take.close();
    } finally {
      place.close();
    }
  }

  static final class Gated extends Goal implements AutoCloseable {
    private final GoalSelector selector;
    private final Goal nativeGoal;
    private final int priority;
    private final java.util.function.BooleanSupplier enabled;
    private boolean closed;

    Gated(GoalSelector selector, WrappedGoal entry, java.util.function.BooleanSupplier enabled) {
      this.selector = selector;
      this.enabled = enabled;
      priority = entry.getPriority();
      nativeGoal = entry.getGoal();
      EnumSet<Flag> flags = EnumSet.noneOf(Flag.class);
      for (Flag f : Flag.values()) if (nativeGoal.hasFlag(f)) flags.add(f);
      setFlags(flags);
      selector.removeGoal(nativeGoal);
      try {
        selector.addGoal(priority, this);
      } catch (RuntimeException | LinkageError failure) {
        selector.addGoal(priority, nativeGoal);
        throw failure;
      }
    }

    public boolean canUse() {
      return enabled.getAsBoolean() && nativeGoal.canUse();
    }

    public boolean canContinueToUse() {
      return enabled.getAsBoolean() && nativeGoal.canContinueToUse();
    }

    public boolean isInterruptable() {
      return nativeGoal.isInterruptable();
    }

    public boolean requiresUpdateEveryTick() {
      return nativeGoal.requiresUpdateEveryTick();
    }

    public void start() {
      nativeGoal.start();
    }

    public void tick() {
      if (enabled.getAsBoolean()) nativeGoal.tick();
    }

    public void stop() {
      nativeGoal.stop();
    }

    public void close() {
      if (closed) return;
      closed = true;
      try {
        selector.removeGoal(this);
      } finally {
        selector.addGoal(priority, nativeGoal);
      }
    }
  }
}
