package casino;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public enum Evento {
    PVP("Torneo PvP", Items.REDSTONE_BLOCK, 0xFFFF5252, "Recibes espada y manzanas.", "La última persona en pie gana."),
    TESORO("Búsqueda del tesoro", Items.GOLD_BLOCK, 0xFFFFC107, "Hay un cofre escondido cerca.", "El primero que lo abra gana."),
    PARKOUR("Carrera de parkour", Items.EMERALD_BLOCK, 0xFF00C853, "Salta de bloque en bloque.", "Llega primero al oro."),
    SPLEEF("Spleef", Items.DIAMOND_BLOCK, 0xFF26C6DA, "Rompe la nieve con tu pala.", "El último que no caiga gana."),
    CONSTRUCCION("Concurso de construcción", Items.LAPIS_BLOCK, 0xFF536DFE, "Tienes creativo por tiempo limitado.", "Los admins eligen al ganador."),
    JEFE("Invasión del jefe", Items.AMETHYST_BLOCK, 0xFFE040FB, "Un jefe gigante ha llegado.", "Derrótenlo entre todos."),
    CREEPERS("Creepers cargados", Items.CREEPER_HEAD, 0xFF76FF03, "Aparecen creepers eléctricos.", "Sobrevive hasta que acabe el tiempo."),
    LLUVIA("Lluvia de creepers", Items.TNT, 0xFFFF6D00, "Cae un creeper eléctrico cada 2 segundos.", "Esquiva: explotan a los 2 segundos.");

    public final String nombre, linea1, linea2;
    public final Item icono;
    public final int color;

    Evento(String n, Item i, int c, String a, String b) {
        nombre = n; icono = i; color = c; linea1 = a; linea2 = b;
    }
}
