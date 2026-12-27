package casino;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

public class MineCasinoClient implements ClientModInitializer {

    // tr: avance de la ruleta (-1 inactiva); cuenta: ticks tras la ruleta; tm: muerte
    static float tr = -1, vel = 1;
    static int cuenta = 0, tm = -1;
    static boolean cartel = false;
    static Evento elegido;
    static String muerto = "", cfg = "111111111";

    static Identifier id(String s) { return Identifier.fromNamespaceAndPath("minecasino", s); }

    static KeyMapping tecla(String nombre, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
            nombre, InputConstants.Type.KEYSYM, key, KeyMapping.Category.MISC));
    }

    static void pedir(String v) { ClientPlayNetworking.send(new MineCasino.Pedido(v)); }

    @Override
    public void onInitializeClient() {
        KeyMapping abrir = tecla("key.minecasino.panel", GLFW.GLFW_KEY_K);
        KeyMapping cerrar = tecla("key.minecasino.cartel", GLFW.GLFW_KEY_X);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (abrir.consumeClick())
                if (ClientPlayNetworking.canSend(MineCasino.Pedido.TYPE)) pedir("abrir");
            while (cerrar.consumeClick()) cartel = false;
            if (mc.level == null) { tr = -1; tm = -1; cartel = false; return; }
            if (tr >= 0) tickRuleta();
            if (tm >= 0 && ++tm > 110) tm = -1;
        });

        ClientPlayNetworking.registerGlobalReceiver(MineCasino.Orden.TYPE, (orden, context) -> {
            String[] a = orden.v().split(":", 2);
            switch (a[0]) {
                case "panel" -> { cfg = a[1]; context.client().gui.setScreen(new Panel()); }
                case "cfg" -> cfg = a[1];
                case "parar" -> { tr = -1; cartel = false; }
                case "muerte" -> {
                    muerto = a[1];
                    tm = 0;
                    sonar(SimpleSoundInstance.forUI(SoundEvents.SOUL_ESCAPE, 0.8f));
                }
                case "girar" -> {
                    String[] g = a[1].split(":");
                    elegido = Evento.values()[Integer.parseInt(g[0])];
                    vel = Juego.VELOCIDADES[Integer.parseInt(g[1])];
                    tr = 0;
                    cuenta = 0;
                    cartel = false;
                }
            }
        });

        HudElementRegistry.addLast(id("hud"), (g, delta) -> {
            float a = delta.getGameTimeDeltaPartialTick(false);
            if (tr >= 0) dibujarRuleta(g, tr < 215 ? tr + a * vel : 215 + cuenta + a);
            if (cartel) dibujarCartel(g);
            if (tm >= 0) dibujarMuerte(g, tm + a);
        });
    }

    static void sonar(SimpleSoundInstance s) { Minecraft.getInstance().getSoundManager().play(s); }

    static boolean cruza(float antes, float punto) { return antes < punto && tr >= punto; }

    static void tickRuleta() {
        if (tr < 215) {
            float antes = tr;
            tr += vel;
            if (cruza(antes, 25)) sonar(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 0.7f));
            if (tr > 30 && tr < 140) sonar(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT, 1.5f));
            for (int p = 80; p <= 140; p += 30)
                if (cruza(antes, p)) sonar(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.2f));
            if (cruza(antes, 150)) sonar(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f));
            if (tr >= 215) cartel = true;
        } else {
            if (cuenta < 200 && cuenta % 20 == 0) sonar(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1f));
            if (cuenta == 200) sonar(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 2f));
            if (++cuenta > 240) tr = -1;
        }
    }

    static int alfa(int c, int a) { return (a << 24) | (c & 0xFFFFFF); }

    // Rectángulo con borde negro, estilo pixel art
    static void caja(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int c) {
        g.fill(x0, y0, x1, y1, 0xFF111111);
        g.fill(x0 + 2, y0 + 2, x1 - 2, y1 - 2, c);
    }

    static void texto(GuiGraphicsExtractor g, String s, float x, float y, float escala, int c) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(escala, escala);
        g.centeredText(Minecraft.getInstance().font, Component.literal(s), 0, 0, c);
        g.pose().popMatrix();
    }

    static void icono(GuiGraphicsExtractor g, Evento ev, int x, int y, float escala) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(escala, escala);
        g.item(new ItemStack(ev.icono), -8, -8);
        g.pose().popMatrix();
    }

    static void dibujarRuleta(GuiGraphicsExtractor g, float ahora) {
        int w = g.guiWidth(), h = g.guiHeight();
        if (ahora < 215) {
            // Baja desde arriba; al final vuelve a subir
            float baja = Math.min(1, ahora / 20f);
            float fuera = (1 - baja) * (1 - baja) + Math.max(0, (ahora - 200) / 15f);
            float escala = Math.min(1f, (h - 16) / 224f);
            g.pose().pushMatrix();
            g.pose().translate(w / 2f, h / 2f - fuera * h);
            g.pose().scale(escala, escala);
            maquina(g, ahora);
            g.pose().popMatrix();
        }
        // Humo
        if (ahora >= 205 && ahora < 265) {
            float p = (ahora - 205) / 60f;
            for (int i = 0; i < 45; i++) {
                double ang = i * 2.4;
                float d = 15 + p * (40 + i % 7 * 14);
                int x = w / 2 + (int) (Math.cos(ang) * d), y = h / 2 + (int) (Math.sin(ang) * d - p * 40);
                int r = 6 + i % 5 * 3 + (int) (p * 12);
                int c = alfa(i % 2 == 0 ? 0xBDBDBD : 0xEEEEEE, (int) (170 * (1 - p)));
                g.fill(x - r, y - r / 2, x + r, y + r / 2, c);
                g.fill(x - r / 2, y - r, x + r / 2, y + r, c);
            }
        }
        // Contador arriba
        if (ahora >= 215) {
            int seg = Math.max(0, (int) Math.ceil((415 - ahora) / 20f));
            g.fill(w / 2 - 80, 6, w / 2 + 80, 52, 0xB0000000);
            g.fill(w / 2 - 80, 50, w / 2 + 80, 52, elegido.color);
            texto(g, elegido.nombre, w / 2f, 11, 1, elegido.color);
            texto(g, seg > 0 ? String.valueOf(seg) : "¡YA!", w / 2f, 26, 2.5f, 0xFFFFFFFF);
        }
        // Bordes y confeti al ganar
        if (ahora >= 150 && ahora < 260) {
            for (int i = 0; i < 20; i++) {
                int c = alfa(elegido.color, 220 * (20 - i) / 20);
                g.fill(i, i, w - i, i + 1, c);
                g.fill(i, h - i - 1, w - i, h - i, c);
                g.fill(i, i + 1, i + 1, h - i - 1, c);
                g.fill(w - i - 1, i + 1, w - i, h - i - 1, c);
            }
            float tc = ahora - 150;
            for (int i = 0; i < 140; i++) {
                float y = -8 - (i * 37 % 90) + tc * (3 + i % 5);
                if (y < -8 || y > h) continue;
                int x = Math.floorMod(i * 97, w) + (int) (Math.sin(tc * 0.15f + i) * 8);
                g.fill(x, (int) y, x + 5, (int) y + 3, Evento.values()[i % Evento.values().length].color);
            }
        }
    }

    // Dibujada alrededor del punto (0,0)
    static void maquina(GuiGraphicsExtractor g, float ahora) {
        // Cúpula
        caja(g, -7, -112, 7, -98, 0xFFD94452);
        caja(g, -24, -100, 24, -90, 0xFFD6A032);
        caja(g, -48, -92, 48, -80, 0xFF8266AE);
        caja(g, -64, -82, 64, -64, 0xFF8266AE);
        for (int x = -46; x <= 40; x += 28) g.fill(x, -76, x + 9, -68, 0xFFE0B455);
        // Banda roja con luces
        caja(g, -78, -66, 78, -40, 0xFFB93A58);
        for (int i = 0; i < 9; i++) {
            int x = -68 + i * 16;
            boolean on = ((int) (ahora / 4) + i) % 2 == 0;
            g.fill(x, -56, x + 7, -49, on ? 0xFFFFF59D : 0xFFC99A36);
        }
        // Cuerpo, ventana y rodillos
        caja(g, -72, -42, 72, 40, 0xFFD6A032);
        caja(g, -62, -42, 62, 38, 0xFF5282B8);
        caja(g, -52, -32, 52, 30, 0xFFE0B455);
        Evento[] lista = Evento.values();
        for (int r = 0; r < 3; r++) {
            int x = -47 + r * 32;
            float parada = 50 + r * 30;
            float giro = Math.max(0, ahora - 30);
            float falta = Math.max(0, parada - giro) / parada;
            float pos = elegido.ordinal() - falta * falta * (36 + r * 12);
            int base = (int) Math.floor(pos);
            caja(g, x, -28, x + 30, 26, 0xFF3D4563);
            g.enableScissor(x + 2, -26, x + 28, 24);
            for (int i = -1; i <= 2; i++) {
                Evento ev = lista[Math.floorMod(base + i, lista.length)];
                icono(g, ev, x + 15, -1 - Math.round((i - (pos - base)) * 28), 1.4f);
            }
            g.disableScissor();
        }
        // Consola, botones y base
        caja(g, -84, 38, 84, 62, 0xFFE0B455);
        for (int i = 0; i < 4; i++) caja(g, -60 + i * 36, 44, -48 + i * 36, 56, 0xFFD94452);
        caja(g, -82, 60, 82, 74, 0xFF3D4563);
        caja(g, -70, 72, 70, 112, 0xFFB93A58);
        caja(g, -32, 74, 32, 100, 0xFFD6A032);
        g.fill(-18, 76, 18, 86, 0xFF2B2F47);
        // Palanca
        float p = ahora < 22 || ahora > 46 ? 0 : (float) Math.sin((ahora - 22) / 24 * Math.PI);
        int y = -28 + (int) (p * 40);
        caja(g, 72, 18, 94, 30, 0xFFD6A032);
        caja(g, 84, y, 90, 22, 0xFFBFC8DA);
        caja(g, 78, y - 12, 96, y + 4, 0xFFE4E8F0);
    }

    static Component bonito(String s) {
        return Component.literal(s).withStyle(e -> e.withFont(new FontDescription.Resource(id("bonita"))));
    }

    static void titulo(GuiGraphicsExtractor g, String s, float x, float y, float escala, int c) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(escala, escala);
        g.centeredText(Minecraft.getInstance().font, bonito(s), 0, 0, c);
        g.pose().popMatrix();
    }

    static void dibujarCartel(GuiGraphicsExtractor g) {
        int cx = g.guiWidth() / 2, y = 60, c = elegido.color;
        g.fill(cx - 124, y - 4, cx + 124, y + 94, 0xFFFFD54F);
        g.fill(cx - 121, y - 1, cx + 121, y + 91, c);
        g.fillGradient(cx - 118, y + 2, cx + 118, y + 88, 0xF22A1B45, 0xF20E0A1C);
        for (int i = -116; i <= 110; i += 14) g.fill(cx + i, y - 4, cx + i + 5, y + 1, 0xFFFFFFFF);
        icono(g, elegido, cx - 100, y + 18, 1.5f);
        icono(g, elegido, cx + 100, y + 18, 1.5f);
        titulo(g, elegido.nombre, cx, y + 10, 1.3f, c);
        texto(g, "CÓMO JUGAR", cx, y + 32, 1, 0xFFFFE082);
        texto(g, elegido.linea1, cx, y + 46, 1, 0xFFFFFFFF);
        texto(g, elegido.linea2, cx, y + 58, 1, 0xFFFFFFFF);
        texto(g, "Pulsa X para cerrar", cx, y + 76, 1, 0xFFB0A8C8);
    }

    static void dibujarMuerte(GuiGraphicsExtractor g, float ahora) {
        int w = g.guiWidth(), h = g.guiHeight();
        float opaco = Math.min(Math.min(1, ahora / 8f), Math.max(0, (110 - ahora) / 15f));
        if (opaco <= 0.05f) return;
        g.fill(0, 0, w, h, alfa(0x14001F, (int) (130 * opaco)));
        // Lluvia de fichas (tu video sin el croma), empieza tras el anuncio
        if (ahora > 10) {
            int lado = Math.max(12, h / 13); // tamaño de cada ficha
            float tc = ahora - 10;
            for (int i = 0; i < 45; i++) {
                int t = lado * (70 + i % 4 * 18) / 100;
                float y = -t - (i * 53 % (h + 40)) * 0.8f + tc * (h / 60f) * (0.8f + i % 3 * 0.25f);
                if (y < -t || y > h) continue;
                int x = Math.floorMod(i * 97 + 13, w), f = (i + (int) (tc / 2)) % 16;
                g.blit(RenderPipelines.GUI_TEXTURED, id("textures/fichas.png"), x, (int) y,
                    (f % 4) * 128, (f / 4) * 128, t, t, 128, 128, 512, 512, alfa(0xFFFFFF, (int) (255 * opaco)));
            }
        }
        int a = Math.max(8, (int) (255 * opaco));
        float e = Math.min(2.4f, w / 180f) * (ahora < 8 ? 1.6f - ahora * 0.075f : 1);
        g.fill(0, h / 2 - 34, w, h / 2 + 30, alfa(0, (int) (170 * opaco)));
        titulo(g, muerto, w / 2f, h / 2f - 28, e, alfa(0xFFD54F, a));
        titulo(g, "Ha perdido en las maquinitas", w / 2f, h / 2f + 6, e * 0.8f, alfa(0xFF4FD8, a));
    }

    record Boton(int x, int y, int w, int h, String texto, int color, Runnable accion) {}

    static class Panel extends Screen {
        private static final String[] DIF = {"Fácil", "Normal", "Difícil", "Apagado"};
        private static final String[] VEL = {"Lenta", "Normal", "Rápida"};
        private static final int[] COLORES = {0xFF00C853, 0xFFFFC107, 0xFF26C6DA, 0xFF7E57C2, 0xFFFF5277, 0xFF536DFE};
        private int pagina = 0, edad = 0; // 0 inicio, 1 eventos, 2 ajustes
        private int total = 0;

        Panel() { super(Component.literal("Panel")); }

        @Override public void tick() { edad++; total++; }

        private void ir(int p) { pagina = p; edad = 8; }

        private record Item_(String texto, int color, Runnable accion) {}

        private int alto(int filas) { return Math.min(46, (height - 80) / filas - 8); }

        private List<Boton> botones() {
            List<Item_> items = new ArrayList<>();
            if (pagina == 0) {
                String[] n = {"Eventos", "Ajustes", "Pronto", "Pronto", "Pronto", "Pronto"};
                for (int i = 0; i < 6; i++) {
                    int destino = i + 1;
                    items.add(new Item_(n[i], COLORES[i], i < 2 ? () -> ir(destino) : () -> { }));
                }
            } else {
                for (Evento ev : Evento.values()) {
                    int i = ev.ordinal(), d = cfg.charAt(i + 1) - '0';
                    String texto = pagina == 2 ? ev.nombre + "\n" + DIF[d]
                        : d == 3 ? ev.nombre + "\n(apagado)" : ev.nombre;
                    items.add(new Item_(texto, d == 3 ? 0xFF616161 : ev.color,
                        pagina == 1 ? () -> { if (d != 3) { pedir("jugar:" + i); onClose(); } } : () -> pedir("dif:" + i)));
                }
                if (pagina == 1) items.add(new Item_("Detener evento", 0xFFFF5277, () -> pedir("parar")));
                else items.add(new Item_("Máquina\n" + VEL[cfg.charAt(0) - '0'], 0xFFFFC107, () -> pedir("vel")));
                if (pagina == 1) items.add(new Item_("Revivir muertos", 0xFF00BFA5, () -> pedir("revivir")));
                items.add(new Item_("Volver", 0xFF90A4AE, () -> ir(0)));
            }
            List<Boton> l = new ArrayList<>();
            int x0 = (int) (width * 0.50f), ancho = width - x0 - 10, n = items.size();
            if (pagina == 0) { // inicio en cuadrícula
                int izq = ancho * 57 / 100, der = ancho - izq - 14, h = alto(3);
                for (int i = 0; i < n; i++) {
                    Item_ it = items.get(i);
                    l.add(new Boton(x0 + 4 + (i % 2) * (izq + 6), height / 2 - (3 * (h + 8) - 8) / 2 + 6 + (i / 2) * (h + 8),
                        i % 2 == 0 ? izq : der, h, it.texto, it.color, it.accion));
                }
            } else { // secciones en lista escalonada
                int paso = Math.min(23, (height - 20) / n);
                int y0 = Math.max(17, (height - n * paso) / 2 + 6);
                for (int i = 0; i < n; i++) {
                    Item_ it = items.get(i);
                    l.add(new Boton(x0 + 30 - i * 3, y0 + i * paso, ancho - 36, paso - 3,
                        it.texto.replace("\n", ": "), it.color, it.accion));
                }
            }
            return l;
        }

        private float l_top() {
            int y = botones().get(0).y();
            return pagina == 0 ? y - 8 : y;
        }

        // El personaje va detrás de todo lo demás
        private void personaje(GuiGraphicsExtractor g, float t) {
            float s = paso((t - 30) / 20f);
            if (s <= 0) return;
            int alto = (int) Math.min(height - 26, width * 0.49f * 855 / 752);
            int ancho = alto * 752 / 855;
            int x = (int) (-ancho * 0.03f - ancho * (1 - s) * 0.6f);
            int y = height - alto + 6 + (int) (Math.sin(t * 0.08f) * 2);

            // Luz de fondo que late
            int brillo = (int) (s * (60 + 15 * Math.sin(t * 0.1f)));
            g.fillGradient(0, height / 3, (int) (width * 0.5f), height, alfa(0x7B1FA2, 0), alfa(0xAD1457, brillo));

            boolean parpadea = total % 80 < 4;
            g.blit(RenderPipelines.GUI_TEXTURED, id(parpadea ? "textures/parpadeo.png" : "textures/personaje.png"),
                x, y, 0, 0, ancho, alto, 752, 855, 752, 855, alfa(0xFFFFFF, (int) (255 * s)));

            int[][] gotas = {{252, 505}, {290, 560}, {345, 500}, {370, 640}, {215, 490}};
            for (int i = 0; i < gotas.length; i++) {
                float f = ((t + i * 13) % 45) / 45f;
                int gx = x + gotas[i][0] * ancho / 752;
                int gy = y + (gotas[i][1] + 110) * alto / 855 + (int) (f * f * (height - (gotas[i][1] + 110) * alto / 855));
                g.fill(gx, gy - 3 - (int) (f * 5), gx + 1, gy, 0xFF050505);
                g.fill(gx - 1, gy, gx + 2, gy + 4, 0xFF050505);
            }

            // Cartel "Studio Umbrax" sobre el personaje
            int cx = x + ancho * 56 / 100, cy = Math.max(3, y - 22);
            int a = Math.max(8, (int) (255 * s));
            g.fillGradient(cx - 68, cy, cx + 68, cy + 22, alfa(0x3A0F5C, a * 9 / 10), alfa(0x12051F, a * 9 / 10));
            g.fill(cx - 68, cy, cx + 68, cy + 1, alfa(0xFF5AD7, a));
            g.fill(cx - 68, cy + 21, cx + 68, cy + 22, alfa(0xB388FF, a));
            int luz = (int) (t * 3 % 200) - 100;
            if (Math.abs(luz) < 62) g.fill(cx + luz, cy + 1, cx + luz + 6, cy + 21, alfa(0xFFFFFF, 40));
            titulo(g, "Studio Umbrax", cx, cy + 6, 1.25f, alfa(0xFFFFFF, a));
        }

        // 0 a 1, con frenado suave
        private static float paso(float t) {
            float p = Math.max(0, Math.min(1, t));
            return 1 - (1 - p) * (1 - p) * (1 - p);
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
            g.fill(0, 0, width, height, alfa(0x0B0014, (int) (175 * paso((total + a) / 10f))));
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
            float t = total + a, p = edad + a;
            personaje(g, t);
            // Divisor arcoíris en zigzag
            int[] arco = {0xFFFF5277, 0xFFFFC107, 0xFF76FF03, 0xFF26C6DA, 0xFF7E57C2};
            int hasta = (int) (height * paso((t - 8) / 16f));
            for (int y = 0; y < hasta; y++) {
                int x = (int) (width * 0.48f - y * width * 0.09f / height) + (y > height * 0.3f && y < height * 0.36f
                    ? (int) (y - height * 0.3f) : y >= height * 0.36f ? (int) (height * 0.06f) : 0) - 6;
                g.fill(x, y, x + 4, y + 1, arco[(y / 12 + total / 3) % arco.length]);
            }
            // Marco del inicio
            if (pagina == 0 && t > 12) {
                int filas = pagina == 0 ? 3 : 5, h = alto(filas), total_h = filas * (h + 8) - 8;
                int x0 = (int) (width * 0.50f) - 4, y0 = height / 2 - total_h / 2 - 2, y1 = y0 + total_h + 14;
                g.fill(x0, y0, width - 6, y1, 0x66120822);
                int c = alfa(0xB388FF, (int) (255 * paso((t - 12) / 10f)));
                g.fill(x0, y0, width - 6, y0 + 2, c);
                g.fill(x0, y1, width - 6, y1 + 2, c);
                g.fill(x0, y0, x0 + 2, y1, c);
                g.fill(width - 8, y0, width - 6, y1, c);
            }
            String encabezado = pagina == 0 ? "CONTROL" : pagina == 1 ? "EVENTOS" : "AJUSTES";
            float arriba = l_top();
            if (t > 14) titulo(g, encabezado, width * 0.75f, Math.max(3, arriba - (pagina == 0 ? 18 : 14)), pagina == 0 ? 1.3f : 1.1f, 0xFFFFFFFF);

            List<Boton> l = botones();
            for (int i = 0; i < l.size(); i++) {
                Boton b = l.get(i);
                float s = paso((p - 14 - i * 2) / 10f);
                if (s <= 0) continue;
                boolean sobre = mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
                int x = b.x + (int) ((1 - s) * width * 0.6f) - (sobre ? 5 : 0);
                g.fill(x + 2, b.y + 2, x + b.w + 2, b.y + b.h + 2, 0x66000000);
                g.fillGradient(x, b.y, x + b.w, b.y + b.h, alfa(b.color, sobre ? 190 : 95), alfa(b.color, sobre ? 130 : 55));
                for (int f = 0; f < b.h; f++)
                    g.fill(x, b.y + f, x + 12 - f * 6 / b.h, b.y + f + 1, b.color);
                String[] lineas = b.texto.split("\n");
                for (int n = 0; n < lineas.length; n++) {
                    float escala = Math.min(1f, (b.w - 18f) / font.width(lineas[n]));
                    texto(g, lineas[n], x + b.w / 2f + 6, b.y + b.h / 2f - lineas.length * 5 + 1 + n * 10, escala, 0xFFFFFFFF);
                }
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent e, boolean doble) {
            if (e.button() == 0 && edad > 14)
                for (Boton b : botones())
                    if (e.x() >= b.x && e.x() < b.x + b.w && e.y() >= b.y && e.y() < b.y + b.h) {
                        sonar(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 1.4f));
                        b.accion.run();
                        return true;
                    }
            return super.mouseClicked(e, doble);
        }

        @Override public boolean isPauseScreen() { return false; }
    }
}
