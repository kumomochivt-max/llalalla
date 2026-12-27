package casino;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Lógica de los eventos en el servidor. */
public class Juego {
    static final String JEFE = "Jefe de las maquinitas";
    static final float[] VELOCIDADES = {0.6f, 1f, 1.7f};
    static final Set<UUID> vivos = new HashSet<>();
    static boolean jefeMuerto;
    static final Map<UUID, String> lugares = new HashMap<>();

    static void consola(MinecraftServer s, String c) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c);
    }

    // dificultad por evento: 0 fácil, 1 normal, 2 difícil, 3 apagado
    static int[] dif = {1, 1, 1, 1, 1, 1, 1, 1};
    static int velocidad = 1;

    private static final List<String> limpieza = new ArrayList<>();
    private static int base;
    private static Evento actual;
    private static boolean jugando;
    private static int reloj, x, y, z;
    private static String dim = "minecraft:overworld";
    private static BlockPos cofre, meta;
    private static ServerLevel mundo;
    private static final Map<UUID, String> modos = new HashMap<>();
    private static final Random azar = new Random();

    private static Path archivo() { return FabricLoader.getInstance().getConfigDir().resolve("minecasino.txt"); }

    static String config() {
        StringBuilder s = new StringBuilder().append(velocidad);
        for (int d : dif) s.append(d);
        return s.toString();
    }

    static void cargar() {
        try {
            String s = Files.readString(archivo()).trim();
            velocidad = s.charAt(0) - '0';
            for (int i = 0; i < dif.length; i++) dif[i] = s.charAt(i + 1) - '0';
        } catch (Exception e) { /* se usan los valores por defecto */ }
    }

    static void enviar(MinecraftServer s, String orden) {
        for (ServerPlayer p : s.getPlayerList().getPlayers())
            if (ServerPlayNetworking.canSend(p, MineCasino.Orden.TYPE))
                ServerPlayNetworking.send(p, new MineCasino.Orden(orden));
    }

    static void pedido(MinecraftServer s, ServerPlayer admin, String v) {
        String[] a = v.split(":");
        if (a[0].equals("parar")) { parar(s); return; }
        if (a[0].equals("revivir")) {
            consola(s, "tp @a[tag=mc_muerto] " + admin.getScoreboardName());
            consola(s, "gamemode survival @a[tag=mc_muerto]");
            consola(s, "tag @a[tag=mc_muerto] remove mc_muerto");
            return;
        }
        if (a[0].equals("jugar")) {
            int i = Integer.parseInt(a[1]);
            if (actual != null || dif[i] == 3) return;
            actual = Evento.values()[i];
            jugando = false;
            x = admin.blockPosition().getX();
            y = admin.blockPosition().getY();
            z = admin.blockPosition().getZ();
            mundo = admin.level();
            dim = admin.level().dimension().identifier().toString();
            reloj = (int) Math.ceil(215 / VELOCIDADES[velocidad]) + 200;
            enviar(s, "girar:" + i + ":" + velocidad);
            return;
        }
        if (a[0].equals("dif")) { int i = Integer.parseInt(a[1]); dif[i] = (dif[i] + 1) % 4; }
        if (a[0].equals("vel")) velocidad = (velocidad + 1) % 3;
        try { Files.writeString(archivo(), config()); } catch (Exception e) { /* sin guardar */ }
        ServerPlayNetworking.send(admin, new MineCasino.Orden((a[0].equals("abrir") ? "panel:" : "cfg:") + config()));
    }

    private static void cmd(MinecraftServer s, String c) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),
            "execute in " + dim + " run " + c);
    }

    private static void decir(MinecraftServer s, String texto) {
        int rgb = actual.color & 0xFFFFFF;
        s.getPlayerList().broadcastSystemMessage(
            Component.literal("[Evento] " + texto).withStyle(e -> e.withColor(rgb)), false);
    }

    private static List<ServerPlayer> participantes(MinecraftServer s) {
        return s.getPlayerList().getPlayers().stream().filter(p -> !p.isSpectator()).toList();
    }

    // Coloca bloques solo donde hay aire y recuerda cómo quitarlos
    private static void zona(MinecraftServer s, int x1, int y1, int z1, int x2, int y2, int z2, String bloque) {
        String region = "fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " ";
        cmd(s, region + bloque + " keep");
        limpieza.add(region + "air replace " + bloque);
    }

    // Suelo, paredes de cristal y luces en las esquinas
    private static void arena(MinecraftServer s, int r, String suelo) {
        zona(s, x - r, base, z - r, x + r, base, z + r, suelo);
        zona(s, x - r, base + 1, z - r, x + r, base + 6, z - r, "glass");
        zona(s, x - r, base + 1, z + r, x + r, base + 6, z + r, "glass");
        zona(s, x - r, base + 1, z - r + 1, x - r, base + 6, z + r - 1, "glass");
        zona(s, x + r, base + 1, z - r + 1, x + r, base + 6, z + r - 1, "glass");
        for (int lx = -r + 4; lx < r; lx += 8)
            for (int lz = -r + 4; lz < r; lz += 8)
                cmd(s, "setblock " + (x + lx) + " " + base + " " + (z + lz) + " sea_lantern replace");
        limpieza.add("fill " + (x - r) + " " + base + " " + (z - r) + " " + (x + r) + " " + base + " " + (z + r) + " air replace sea_lantern");
    }

    private static void entrar(MinecraftServer s) {
        cmd(s, "tp @a[gamemode=!spectator] " + x + " " + (base + 1) + " " + z);
    }

    private static int entre(int r) { return azar.nextInt(r * 2 - 1) - r + 1; }

    private static void iniciar(MinecraftServer s) {
        jugando = true;
        jefeMuerto = false;
        vivos.clear();
        participantes(s).forEach(p -> vivos.add(p.getUUID()));
        int d = dif[actual.ordinal()];
        int alto = y + 30;
        base = Math.min(y + (actual == Evento.CONSTRUCCION ? 70 : 40), 300);
        limpieza.clear();
        cmd(s, "gamerule mob_griefing false");
        reloj = 20 * 180; // 3 minutos
        switch (actual) {
            case PVP -> {
                arena(s, 30, "stone_bricks");
                for (int i = 0; i < 24; i++) {
                    int cx = x + entre(27), cz = z + entre(27);
                    zona(s, cx, base + 1, cz, cx + 1, base + 2, cz, "cobblestone");
                }
                entrar(s);
                cmd(s, "spreadplayers " + x + " " + z + " 5 25 under " + (base + 4) + " false @a[gamemode=!spectator]");
                participantes(s).forEach(p -> {
                    String n = p.getScoreboardName();
                    cmd(s, "give " + n + " " + (d == 0 ? "diamond_sword" : d == 1 ? "iron_sword" : "stone_sword"));
                    cmd(s, "give " + n + " golden_apple " + (3 - d));
                });
            }
            case TESORO -> {
                arena(s, 25, "grass_block");
                for (int i = 0; i < 70; i++) {
                    int cx = x + entre(25), cz = z + entre(25);
                    zona(s, cx, base + 1, cz, cx, base + 1 + azar.nextInt(3), cz, "hay_block");
                }
                int cx = x + 8 + azar.nextInt(14), cz = z + entre(24);
                cofre = new BlockPos(cx, base + 1, cz);
                cmd(s, "setblock " + cx + " " + (base + 1) + " " + cz + " chest replace");
                entrar(s);
            }
            case PARKOUR -> {
                int salto = 3 + d / 2;
                cmd(s, "fill " + (x - 2) + " " + alto + " " + (z - 2) + " " + (x + 2) + " " + alto + " " + z + " emerald_block keep");
                int px = x, py = alto, pz = z;
                for (int i = 0; i < 12 + d * 4; i++) {
                    pz += salto;
                    px += azar.nextInt(3) - 1;
                    if (i % 4 == 3) py++;
                    cmd(s, "setblock " + px + " " + py + " " + pz + " lime_concrete keep");
                }
                meta = new BlockPos(px, py, pz + salto);
                cmd(s, "setblock " + px + " " + py + " " + (pz + salto) + " gold_block keep");
                cmd(s, "effect give @a resistance 200 4 true");
                cmd(s, "tp @a[gamemode=!spectator] " + x + " " + (alto + 1) + " " + (z - 1));
            }
            case SPLEEF -> {
                int r = 15 - d * 3;
                arena(s, r, "snow_block");
                entrar(s);
                cmd(s, "effect give @a resistance 200 4 true");
                cmd(s, "give @a[gamemode=!spectator] diamond_shovel[enchantments={efficiency:5}]");
            }
            case CONSTRUCCION -> {
                String[] temas = {"una casa del árbol", "un dragón", "un casino", "un barco", "tu comida favorita"};
                decir(s, "Tema: " + temas[azar.nextInt(temas.length)]);
                reloj = 20 * 60 * (8 - d * 3);
                modos.clear();
                arena(s, 28, "smooth_quartz");
                for (int l = -28; l <= 28; l += 14) {
                    zona(s, x + l, base + 1, z - 27, x + l, base + 1, z + 27, "stone_brick_slab");
                    zona(s, x - 27, base + 1, z + l, x + 27, base + 1, z + l, "stone_brick_slab");
                }
                entrar(s);
                participantes(s).forEach(p -> {
                    modos.put(p.getUUID(), p.gameMode().getName());
                    cmd(s, "gamemode creative " + p.getScoreboardName());
                });
            }
            case JEFE -> {
                arena(s, 22, "polished_deepslate");
                entrar(s);
                int vida = 100 + d * 150;
                cmd(s, "summon ravager " + (x + 10) + " " + (base + 1) + " " + z + " {CustomName:\"" + JEFE
                    + "\",PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:" + vida
                    + "}],Health:" + vida + "f}");
                reloj = 20 * 600;
            }
            case CREEPERS -> {
                arena(s, 20, "moss_block");
                entrar(s);
                for (int i = 0; i < 4 + d * 4; i++)
                    cmd(s, "summon creeper " + (x + entre(18)) + " " + (base + 1) + " " + (z + entre(18))
                        + " {powered:1b,Tags:[\"mc_creeper\"]}");
                reloj = 20 * 90;
            }
            case LLUVIA -> {
                arena(s, 18, "black_concrete");
                entrar(s);
                reloj = 20 * (60 + d * 30);
            }
        }
    }

    static void tick(MinecraftServer s) {
        if (actual == null) return;
        reloj--;
        if (!jugando) {
            if (reloj == 200) decir(s, actual.nombre + ": " + actual.linea1 + " " + actual.linea2);
            if (reloj <= 0) iniciar(s);
            return;
        }
        // Un creeper cargado cada 40 ticks (2 s) que explota a los 40 ticks
        if (actual == Evento.LLUVIA && reloj > 40 && reloj % 40 == 0) {
            int r = 16;
            cmd(s, "summon creeper " + (x + entre(r)) + " " + (base + 1) + " " + (z + entre(r))
                + " {powered:1b,ignited:1b,Fuse:40s,Tags:[\"mc_creeper\"]}");
        }
        for (ServerPlayer p : participantes(s)) {
            if (!vivos.contains(p.getUUID())) continue;
            if (actual == Evento.PARKOUR) {
                if (p.getY() < y + 26) cmd(s, "tp " + p.getScoreboardName() + " " + x + " " + (y + 31) + " " + (z - 1));
                if (p.blockPosition().below().equals(meta)) { ganar(s, p.getScoreboardName()); return; }
            }
            if (actual == Evento.SPLEEF && p.getY() < base - 2) {
                vivos.remove(p.getUUID());
                cmd(s, "tp " + p.getScoreboardName() + " " + x + " " + y + " " + z);
                decir(s, p.getScoreboardName() + " cayó.");
            }
        }
        vivos.removeIf(id -> s.getPlayerList().getPlayer(id) == null);
        boolean eliminacion = actual == Evento.PVP || actual == Evento.SPLEEF;
        if (eliminacion && vivos.size() <= 1 && s.getPlayerList().getPlayers().size() > 1) {
            ServerPlayer g = vivos.isEmpty() ? null : s.getPlayerList().getPlayer(vivos.iterator().next());
            ganar(s, g == null ? "nadie" : g.getScoreboardName());
        } else if (actual == Evento.JEFE && jefeMuerto) {
            ganar(s, "todos los jugadores");
        } else if (reloj <= 0) {
            decir(s, actual == Evento.LLUVIA || actual == Evento.CREEPERS
                ? "¡Sobrevivieron " + vivos.size() + " jugadores!" : "¡Se acabó el tiempo!");
            parar(s);
        }
    }

    static void abrirBloque(ServerPlayer p, BlockPos pos) {
        if (jugando && actual == Evento.TESORO && pos.equals(cofre))
            ganar(p.level().getServer(), p.getScoreboardName());
    }

    private static void ganar(MinecraftServer s, String nombre) {
        decir(s, "¡Ganador: " + nombre + "!");
        if (actual == Evento.TESORO) cmd(s, "give " + nombre + " diamond " + (8 - dif[actual.ordinal()] * 2));
        parar(s);
    }

    static void parar(MinecraftServer s) {
        if (actual == null) return;
        int alto = y + 30;
        if (jugando) switch (actual) {
            case TESORO -> { if (cofre != null) cmd(s, "setblock " + cofre.getX() + " " + cofre.getY() + " " + cofre.getZ() + " air"); }
            case PARKOUR -> {
                for (String b : new String[]{"emerald_block", "lime_concrete", "gold_block"})
                    for (int dy = 0; dy <= 6; dy++)
                        cmd(s, "fill " + (x - 30) + " " + (alto + dy) + " " + (z - 2) + " " + (x + 30) + " " + (alto + dy) + " " + (z + 100) + " air replace " + b);
                cmd(s, "tp @a[gamemode=!spectator] " + x + " " + y + " " + z);
            }
            case CONSTRUCCION -> modos.forEach((id, modo) -> {
                ServerPlayer p = s.getPlayerList().getPlayer(id);
                if (p != null && !p.isSpectator()) cmd(s, "gamemode " + modo + " " + p.getScoreboardName());
            });
            case JEFE -> cmd(s, "kill @e[type=ravager,name=\"" + JEFE + "\"]");
            case CREEPERS, LLUVIA -> cmd(s, "kill @e[tag=mc_creeper]");
            default -> { }
        }
        if (jugando) {
            if (actual != Evento.PARKOUR) cmd(s, "tp @a[gamemode=!spectator] " + x + " " + y + " " + z);
            // En construcción la arena se queda para admirar las obras
            if (actual != Evento.CONSTRUCCION) {
                cmd(s, "kill @e[type=item,x=" + x + ",y=" + base + ",z=" + z + ",distance=..50]");
                limpieza.forEach(c -> cmd(s, c));
            }
            cmd(s, "gamerule mob_griefing true");
        }
        limpieza.clear();
        actual = null;
        jugando = false;
        enviar(s, "parar");
    }
}
