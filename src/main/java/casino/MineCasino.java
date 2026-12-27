package casino;

import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.world.level.GameType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;

public class MineCasino implements ModInitializer {

    public record Pedido(String v) implements CustomPacketPayload {
        public static final Type<Pedido> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("minecasino", "pedido"));
        public static final StreamCodec<ByteBuf, Pedido> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Pedido::v, Pedido::new);
        @Override public Type<Pedido> type() { return TYPE; }
    }

    public record Orden(String v) implements CustomPacketPayload {
        public static final Type<Orden> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("minecasino", "orden"));
        public static final StreamCodec<ByteBuf, Orden> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Orden::v, Orden::new);
        @Override public Type<Orden> type() { return TYPE; }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(Pedido.TYPE, Pedido.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Orden.TYPE, Orden.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(Pedido.TYPE, (pedido, context) -> {
            ServerPlayer p = context.player();
            if (!p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) return;
            Juego.pedido(context.server(), p, pedido.v());
        });

        ServerTickEvents.END_SERVER_TICK.register(Juego::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(s -> Juego.cargar());
        ServerLifecycleEvents.SERVER_STOPPING.register(Juego::parar);

        ServerLivingEntityEvents.AFTER_DEATH.register((e, causa) -> {
            if (e instanceof ServerPlayer muerto) {
                Juego.vivos.remove(muerto.getUUID());
                Juego.lugares.put(muerto.getUUID(), "execute in " + muerto.level().dimension().identifier()
                    + " run tp " + muerto.getScoreboardName() + " " + muerto.getX() + " " + muerto.getY() + " " + muerto.getZ());
                Juego.enviar(muerto.level().getServer(), "muerte:" + muerto.getScoreboardName());
            } else if (e.getName().getString().equals(Juego.JEFE)) {
                Juego.jefeMuerto = true;
            }
        });

        // Sin pantalla de "Has muerto": reaparece al instante como espectador
        ServerLifecycleEvents.SERVER_STARTED.register(s -> Juego.consola(s, "gamerule immediate_respawn true"));
        ServerPlayerEvents.AFTER_RESPAWN.register((viejo, nuevo, seguiaVivo) -> {
            if (seguiaVivo) return;
            nuevo.setGameMode(GameType.SPECTATOR);
            nuevo.addTag("mc_muerto");
            String volver = Juego.lugares.remove(nuevo.getUUID());
            if (volver != null) Juego.consola(nuevo.level().getServer(), volver);
        });

        UseBlockCallback.EVENT.register((jugador, mundo, mano, golpe) -> {
            if (jugador instanceof ServerPlayer p) Juego.abrirBloque(p, golpe.getBlockPos());
            return InteractionResult.PASS;
        });
    }
}
