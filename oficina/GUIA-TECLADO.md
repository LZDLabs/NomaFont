
TECLADO DO SISTEMA (pronto; funciona em todos os apps do celular):
@Serializable data class EstiloTeclado(id:String, nome:String, fundo:Int, fundo2:Int, tecla:Int, letra:Int, destaque:Int, raio:Int=10 (0..26), espaco:Int=6 (2..12), altura:Int=52 (42..66), tamanhoLetra:Int=21 (16..28), sombra:Boolean=false, contorno:Boolean=false, numeros:Boolean=false, vibrar:Boolean=true, fonte:FonteTeclado=MANROPE, arranjo:Arranjo=QWERTY)  // cores são Int ARGB: 0xFF12101A.toInt(). fundo→fundo2 é um degradê
cor(int):Color   argb(Color):Int   FonteTeclado.entries e Arranjo.entries têm .nome para mostrar
TecladoVisual(estilo, modifier, escala=0.55f)  // desenha a prévia fiel; escala 1f em tela cheia, 0.55f num cartão largo, 0.3f em meia largura. Nunca dê altura fixa
TecladoDoSistema.usar(context, estilo)  .emUso(context):EstiloTeclado  .ligado(context):Boolean  .escolhido(context):Boolean  .abrirAjustes(context)  .escolher(context)
Para funcionar, a pessoa precisa 1) ligar em abrirAjustes 2) escolher em escolher(). Mostre esses dois passos com clareza e o estado de cada um, relendo ligado/escolhido ao voltar ao app com LaunchedEffect e delay de 800 ms em laço. Um campo de texto para testar ajuda.
