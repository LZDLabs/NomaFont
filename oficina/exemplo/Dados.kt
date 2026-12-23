@Serializable
data class Gole(val ml: Int, val hora: String, val dia: Long)

data class Copo(val nome: String, val ml: Int, val icone: ImageVector)

val COPOS = listOf(
    Copo("Xícara", 150, Icons.Rounded.Coffee),
    Copo("Copo", 250, Icons.Rounded.LocalDrink),
    Copo("Garrafa", 500, Icons.Rounded.WaterDrop),
)

fun hoje(): Long = java.time.LocalDate.now().toEpochDay()

/** Uma semana de exemplo, para o app nascer com vida. */
fun golesDeExemplo(): List<Gole> = listOf(1600, 2100, 1250, 2300, 1900, 2050).flatMapIndexed { i, total ->
    listOf(Gole(total / 2, "09:20", hoje() - 6 + i), Gole(total - total / 2, "16:05", hoje() - 6 + i))
} + listOf(Gole(250, "08:10", hoje()), Gole(500, "10:45", hoje()), Gole(250, "13:30", hoje()))

fun litros(ml: Int): String = String.format(java.util.Locale("pt", "BR"), "%.1f L", ml / 1000f)
