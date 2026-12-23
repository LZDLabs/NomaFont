@Composable
fun TelaHoje(goles: List<Gole>, meta: Int, aoBeber: (Int) -> Unit, aoDesfazer: (Gole) -> Unit, rodape: @Composable () -> Unit) {
    val deHoje = goles.filter { it.dia == hoje() }
    val total = deHoje.sumOf { it.ml }
    var outro by remember { mutableStateOf(false) }

    Tela("Hoje", subtitulo = if (total >= meta) "Meta batida. Bom trabalho." else "Faltam ${litros(meta - total)} para a meta", rodape = rodape) {
        item { Garrafa(total, meta) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                COPOS.forEach { copo ->
                    Cartao(Modifier.weight(1f), aoTocar = { aoBeber(copo.ml) }, margem = 14.dp) {
                        Simbolo(copo.icone)
                        Text(copo.nome, style = MaterialTheme.typography.titleSmall)
                        Text("${copo.ml} ml", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Titulo("Goles de hoje", acao = "Outro valor") { outro = true } }
        if (deHoje.isEmpty()) item { Vazio(Icons.Rounded.WaterDrop, "Nada ainda", "Toque num copo aí em cima quando beber.") }
        items(deHoje.reversed()) { gole ->
            Linha("${gole.ml} ml", Modifier.animateItem(), subtitulo = gole.hora, icone = Icons.Rounded.WaterDrop) {
                IconButton({ aoDesfazer(gole) }) { Icon(Icons.Rounded.Close, "Desfazer", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    if (outro) {
        var ml by remember { mutableFloatStateOf(300f) }
        Folha("Quanto você bebeu?", aoFechar = { outro = false }) {
            Text("${ml.toInt()} ml", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Slider(ml, { ml = (it / 50).toInt() * 50f }, valueRange = 50f..1000f)
            Botao("Adicionar", Modifier.fillMaxWidth(), Icons.Rounded.Add) { aoBeber(ml.toInt()); outro = false }
        }
    }
}

/** O destaque da tela: água que sobe e balança conforme a meta. */
@Composable
private fun Garrafa(total: Int, meta: Int) {
    val nivel by animateFloatAsState((total / meta.toFloat()).coerceIn(0f, 1f), mola(), label = "nivel")
    val fase by rememberInfiniteTransition(label = "onda").animateFloat(0f, 6.283f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "fase")
    val a = MaterialTheme.colorScheme.primary
    val b = MaterialTheme.colorScheme.secondary
    Box(Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.surfaceContainer)) {
        Canvas(Modifier.fillMaxSize()) {
            for (camada in 0..1) {
                val topo = size.height * (1 - nivel * .86f) - camada * 10
                val onda = Path().apply {
                    moveTo(0f, size.height)
                    for (x in 0..size.width.toInt() step 8) lineTo(x.toFloat(), topo + kotlin.math.sin(x / size.width * 7 + fase + camada * 2) * 12)
                    lineTo(size.width, topo + kotlin.math.sin(7 + fase + camada * 2) * 12); lineTo(size.width, size.height); close()
                }
                drawPath(onda, Brush.verticalGradient(listOf(if (camada == 0) b else a, a), topo, size.height), alpha = if (camada == 0) .4f else 1f)
            }
        }
        Column(Modifier.padding(24.dp)) {
            Text(litros(total), style = MaterialTheme.typography.displayLarge)
            Text("de ${litros(meta)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("${(nivel * 100).toInt()}%", Modifier.align(Alignment.BottomEnd).padding(24.dp), style = MaterialTheme.typography.headlineLarge, color = sobre(a))
    }
}
