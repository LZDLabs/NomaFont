@Composable
fun App() {
    var goles by rememberGuardado("goles", golesDeExemplo())
    var meta by rememberGuardado("meta", 2000)
    var aba by remember { mutableIntStateOf(0) }
    val abas: @Composable () -> Unit = {
        Abas(listOf(Aba(Icons.Rounded.WaterDrop, "Hoje"), Aba(Icons.Rounded.BarChart, "Semana")), aba) { aba = it }
    }
    BackHandler(aba != 0) { aba = 0 }
    AnimatedContent(aba, label = "tela") { atual ->
        if (atual == 0) TelaHoje(
            goles, meta,
            aoBeber = { ml -> goles = goles + Gole(ml, java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), hoje()) },
            aoDesfazer = { gole -> goles = goles - gole },
            rodape = abas,
        ) else TelaSemana(goles, meta, aoMudarMeta = { meta = it }, rodape = abas)
    }
}
