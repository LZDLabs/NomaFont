@Composable
fun TelaSemana(goles: List<Gole>, meta: Int, aoMudarMeta: (Int) -> Unit, rodape: @Composable () -> Unit) {
    val dias = (6 downTo 0).map { hoje() - it }
    val totais = dias.map { dia -> goles.filter { it.dia == dia }.sumOf { it.ml } }
    val batidos = totais.count { it >= meta }
    Tela("Semana", subtitulo = "Média de ${litros(totais.average().toInt())} por dia", rodape = rodape) {
        item {
            CartaoDestaque {
                Text("Meta batida em", style = MaterialTheme.typography.titleSmall)
                Text(if (batidos == 1) "1 dia" else "$batidos dias", style = MaterialTheme.typography.displayMedium)
                Text(if (batidos > 3) "Ritmo ótimo, continue assim." else "Um copo ao acordar já ajuda.")
            }
        }
        item {
            Cartao(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().height(190.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
                    totais.forEachIndexed { i, total ->
                        val altura by animateFloatAsState((total / (meta * 1.3f)).coerceIn(.04f, 1f), mola(), label = "barra")
                        val bateu = total >= meta
                        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Bottom, Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth().fillMaxHeight(altura * .84f).clip(MaterialTheme.shapes.small)
                                    .background(if (bateu) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                java.time.LocalDate.ofEpochDay(dias[i]).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale("pt", "BR")),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item { Titulo("Sua meta") }
        item {
            Cartao(Modifier.fillMaxWidth()) {
                Deslizante("Por dia", meta.toFloat(), 1000f..4000f, mostra = litros(meta)) { aoMudarMeta((it / 100).toInt() * 100) }
            }
        }
    }
}
