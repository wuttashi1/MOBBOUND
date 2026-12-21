package mobbound;

import io.netty.channel.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.*;

// Only immutable packet data crosses the channel thread boundary.
class PacketInput extends ChannelInboundHandlerAdapter {
  record View(float yaw, float pitch) {}

  volatile View view;
  final AtomicBoolean attack = new AtomicBoolean(), use = new AtomicBoolean();

  public void channelRead(ChannelHandlerContext ctx, Object packet) throws Exception {
    if (packet instanceof ServerboundMovePlayerPacket m && m.hasRotation()) {
      float y = m.getYRot(0), x = m.getXRot(0);
      if (Float.isFinite(y) && Float.isFinite(x)) view = new View(y, Math.clamp(x, -90f, 90f));
    }
    if (packet instanceof ServerboundSpectatorActionPacket
        || packet instanceof ServerboundAttackPacket
        || packet instanceof ServerboundSwingPacket) attack.set(true);
    if (packet instanceof ServerboundUseItemPacket
        || packet instanceof ServerboundUseItemOnPacket
        || packet instanceof ServerboundInteractPacket) use.set(true);
    super.channelRead(ctx, packet);
  }
}

final class InputBridge extends PacketInput {
  final ChannelPipeline pipe;
  final CraftPlayer player;

  InputBridge(Player p) {
    player = (CraftPlayer) p;
    view = new View(p.getYaw(), p.getPitch());
    pipe = player.getHandle().connection.connection.channel.pipeline();
    pipe.addBefore("packet_handler", "mobbound", this);
  }

  static ClientboundPlayerAbilitiesPacket stationary(
      net.minecraft.world.entity.player.Abilities actual) {
    var copy = new net.minecraft.world.entity.player.Abilities();
    copy.flying = actual.flying;
    copy.mayfly = actual.mayfly;
    copy.invulnerable = actual.invulnerable;
    copy.instabuild = actual.instabuild;
    copy.setWalkingSpeed(actual.getWalkingSpeed());
    copy.setFlyingSpeed(0);
    return new ClientboundPlayerAbilitiesPacket(copy);
  }

  void freezeCamera() {
    var handle = player.getHandle();
    handle.connection.send(stationary(handle.getAbilities()));
  }

  void follow(Mob m) {
    Location eye = m.getEyeLocation();
    Location pos = eye.subtract(0, player.getEyeHeight(), 0);
    if (player.getLocation().distanceSquared(pos) < 0.0004) return;
    player
        .getHandle()
        .connection
        .internalTeleport(
            new PositionMoveRotation(new Vec3(pos.getX(), pos.getY(), pos.getZ()), Vec3.ZERO, 0, 0),
            Relative.ROTATION);
  }

  void close() {
    try {
      if (pipe.context(this) != null) pipe.remove(this);
    } finally {
      if (player.isOnline()) player.getHandle().onUpdateAbilities();
    }
  }
}
