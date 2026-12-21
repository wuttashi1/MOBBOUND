package mobbound;

import java.util.function.Predicate;
import net.minecraft.world.entity.ai.goal.*;

// A few native abilities can start without MOVE/LOOK, or while priority is
// yielded to avoidance. Run exactly the original instance on player request.
final class ReservedGoal implements AutoCloseable {
  final GoalSelector selector;
  final Goal goal;
  final int priority;
  private boolean running, closed;

  private ReservedGoal(GoalSelector selector, WrappedGoal entry) {
    this.selector = selector;
    goal = entry.getGoal();
    priority = entry.getPriority();
    selector.removeGoal(goal);
  }

  static ReservedGoal take(GoalSelector selector, Predicate<Goal> filter) {
    for (var entry : selector.getAvailableGoals()) {
      if (filter.test(entry.getGoal())) return new ReservedGoal(selector, entry);
    }
    throw new IllegalStateException("Отсутствует штатная задача существа");
  }

  boolean start() {
    if (closed || running || !goal.canUse()) return false;
    running = true;
    goal.start();
    return true;
  }

  boolean tick() {
    if (!running || !goal.canContinueToUse()) return false;
    goal.tick();
    return true;
  }

  void stop() {
    if (!running) return;
    running = false;
    goal.stop();
  }

  public void close() {
    if (closed) return;
    closed = true;
    try {
      stop();
    } finally {
      if (selector.getAvailableGoals().stream().noneMatch(g -> g.getGoal() == goal))
        selector.addGoal(priority, goal);
    }
  }
}
