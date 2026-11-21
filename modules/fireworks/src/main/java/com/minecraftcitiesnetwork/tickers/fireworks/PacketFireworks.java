package com.minecraftcitiesnetwork.tickers.fireworks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.FireworkExplosion;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemFireworks;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The only class that names packetevents' types. The firework exists only as packets sent to
 * the players who see it: no entity is added to the world, so it cannot damage anyone or knock
 * them back.
 */
public final class PacketFireworks implements FireworkShow {

    /** The firework rocket's metadata slot that holds the item it was made from. */
    private static final int FIREWORK_ITEM_INDEX = 8;
    /** The entity status that makes a firework rocket show its explosion. */
    private static final int EXPLODE_STATUS = 17;
    private static final double UPWARD_SPEED = 0.05;

    /** Counts down from far above any real entity's id, so the two never meet. */
    private final AtomicInteger nextEntityId = new AtomicInteger(Integer.MAX_VALUE / 2);

    public PacketFireworks() {
    }

    @Override
    public @NotNull Runnable launch(@NotNull Location at, @NotNull Collection<Player> viewers,
                                    @NotNull FireworkSettings settings) {
        int entityId = this.nextEntityId.getAndDecrement();
        FireworkExplosion explosion = new FireworkExplosion(shape(settings.shape()), settings.colors(),
                settings.fadeColors(), settings.trail(), settings.flicker());
        ItemStack rocket = ItemStack.builder().type(ItemTypes.FIREWORK_ROCKET).amount(1)
                .component(ComponentTypes.FIREWORKS, new ItemFireworks(1, List.of(explosion))).build();
        List<Player> watching = List.copyOf(viewers);
        send(watching, new WrapperPlayServerSpawnEntity(entityId, UUID.randomUUID(), EntityTypes.FIREWORK_ROCKET,
                new com.github.retrooper.packetevents.protocol.world.Location(at.getX(), at.getY(), at.getZ(), 0f, 0f),
                0f, 0, new Vector3d(0, UPWARD_SPEED, 0)));
        send(watching, new WrapperPlayServerEntityMetadata(entityId,
                List.<EntityData<?>>of(new EntityData<>(FIREWORK_ITEM_INDEX, EntityDataTypes.ITEMSTACK, rocket))));
        return () -> {
            send(watching, new WrapperPlayServerEntityStatus(entityId, EXPLODE_STATUS));
            send(watching, new WrapperPlayServerDestroyEntities(entityId));
        };
    }

    private static void send(@NotNull List<Player> viewers, @NotNull PacketWrapper<?> packet) {
        for (Player viewer : viewers) {
            if (viewer.isOnline()) {
                PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, packet);
            }
        }
    }

    private static @NotNull FireworkExplosion.Shape shape(@NotNull String name) {
        return switch (name) {
            case "SMALL_BALL" -> FireworkExplosion.Shape.SMALL_BALL;
            case "LARGE_BALL" -> FireworkExplosion.Shape.LARGE_BALL;
            case "STAR" -> FireworkExplosion.Shape.STAR;
            case "BURST" -> FireworkExplosion.Shape.BURST;
            default -> FireworkExplosion.Shape.CREEPER;
        };
    }
}
