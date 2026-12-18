package app.dionisio.ui

import app.dionisio.codec.ImageFormat
import app.dionisio.docs.DocFormat
import app.dionisio.docs.Orientation
import app.dionisio.docs.Paper
import app.dionisio.docs.Scaling
import app.dionisio.docs.TextMode
import app.dionisio.engine.BrushKind
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.LayerBlend
import app.dionisio.engine.Look
import app.dionisio.engine.LookGroup
import app.dionisio.engine.Resample
import app.dionisio.engine.ShapeKind

/** Explicação mostrada ao passar o mouse: o que faz, como usar e um exemplo. */
class Help(val what: String, val how: String = "", val example: String = "")

/*
 * Os textos dos itens de enum usam `when` sem `else`: item novo sem explicação não compila.
 * Menus e botões são procurados pelo rótulo em [Guide]; GuideTest confere se algum ficou sem texto.
 */

val Tool.help: Help
    get() = when (this) {
        Tool.SELECT -> Help(
            "Marca um retângulo da imagem. O que você fizer depois vale só para essa parte.",
            "Arraste para marcar e arraste por dentro para mover. Com Ctrl, move uma cópia. Shift soma outra área e Alt tira.",
            "mudar um logotipo de lugar ou copiar um pedaço de um print.",
        )
        Tool.LASSO -> Help(
            "Marca uma área de qualquer formato, desenhada à mão.",
            "Contorne com o botão pressionado; ao soltar, o contorno se fecha sozinho. Shift soma e Alt tira.",
            "contornar uma pessoa para copiá-la em outra foto.",
        )
        Tool.WAND -> Help(
            "Seleciona com um clique os pontos de cor parecida com a do lugar clicado.",
            "Clique na cor. Se pegar pouco, aumente a Tolerância; se pegar demais, diminua. Shift soma outra cor.",
            "clicar no céu e mudar a cor só dele.",
        )
        Tool.CROP -> Help(
            "Corta a imagem e joga fora o que ficou do lado de fora.",
            "Arraste a área, acerte pelas alças e tecle Enter. Em Proporção, escolha um formato pronto. Esc desiste.",
            "1:1 para foto de perfil ou 16:9 para capa de vídeo.",
        )
        Tool.STRAIGHTEN -> Help(
            "Deixa reta, vista de frente, uma folha fotografada de lado.",
            "Os quatro pontos tentam achar a folha sozinhos. Leve cada um ao canto certo e tecle Enter.",
            "a foto torta de um contrato vira uma página reta, pronta para o PDF.",
        )
        Tool.STEP -> Help(
            "Põe círculos numerados na ordem: 1, 2, 3…",
            "Cada clique coloca o próximo número. Arraste para acertar o lugar. Desfazer volta a contagem.",
            "mostrar num print onde clicar primeiro, depois e por último.",
        )
        Tool.PENCIL -> Help(
            "Traço duro, sem suavizar a borda: cada ponto é um pixel inteiro.",
            "Botão esquerdo usa a Cor 1 e o direito, a Cor 2. Com Shift, liga em linha reta ao traço anterior.",
            "desenhar um ícone ou pixel art com o zoom bem perto.",
        )
        Tool.BRUSH -> Help(
            "Pinta à mão livre com 10 tipos de pincel, do liso à aquarela.",
            "Escolha o tipo e o tamanho na barra de cima. As teclas [ e ] mudam o tamanho. Botão direito pinta com a Cor 2.",
            "o Marcador para destacar uma frase em um documento.",
        )
        Tool.ERASER -> Help(
            "Apaga o que está na camada ativa.",
            "Na camada Fundo, pinta com a Cor 2; nas outras, deixa transparente e mostra o que está embaixo.",
            "limpar um rabisco sem tocar na foto, se ele estiver em outra camada.",
        )
        Tool.FILL -> Help(
            "Preenche uma área de cor parecida com a cor escolhida.",
            "Clique dentro da área. Se a tinta vazar, diminua a Tolerância. Botão direito usa a Cor 2.",
            "colorir um desenho de contorno fechado.",
        )
        Tool.GRADIENT -> Help(
            "Faz uma passagem suave entre duas cores ou de uma cor até o transparente.",
            "Arraste do começo ao fim da transição. Shift mantém o ângulo reto. Cobre a seleção ou a camada inteira.",
            "fundo de um cartaz ou escurecer o rodapé de uma foto para pôr texto.",
        )
        Tool.PICKER -> Help(
            "Copia uma cor da própria imagem.",
            "Botão esquerdo guarda na Cor 1 e o direito, na Cor 2. Depois, volta à ferramenta anterior.",
            "pegar o azul exato de uma marca para escrever com ele.",
        )
        Tool.TEXT -> Help(
            "Escreve sobre a imagem com qualquer fonte instalada no Windows.",
            "Clique onde o texto começa e digite. Ctrl+Enter ou um clique fora confirma. A cor é a Cor 1.",
            "legenda em uma foto ou o preço em um anúncio.",
        )
        Tool.SHAPE -> Help(
            "Desenha 25 formas prontas, como setas, balões, estrelas e polígonos.",
            "Arraste para criar; depois mova, gire e ajuste pelas alças. Shift deixa quadrado ou redondo. Enter fixa.",
            "uma seta vermelha apontando para um botão em um print.",
        )
        Tool.RETOUCH -> Help(
            "Corrige partes da foto com o pincel: apaga objetos, desfoca, pixela, clona ou desfaz.",
            "Escolha o modo na barra de cima e pinte sobre a área.",
            "apagar uma lixeira da paisagem ou esconder um CPF.",
        )
        Tool.ZOOM -> Help(
            "Aproxima ou afasta a visão. A imagem não muda.",
            "Clique para aproximar e use o botão direito para afastar.",
            "chegar perto para acertar um detalhe e voltar com Ctrl+0.",
        )
        Tool.HAND -> Help(
            "Arrasta a visão quando a imagem é maior que a janela.",
            "Nem precisa trocar de ferramenta: segure Espaço, ou o botão do meio do mouse, e arraste.",
            "percorrer uma foto grande com o zoom em 300%.",
        )
    }

val CaptureKind.help: Help
    get() = when (this) {
        CaptureKind.PART -> Help("Copia um pedaço da tela ou uma janela só.", "A tela escurece: arraste para marcar, ou clique na janela que se ilumina. Esc desiste.", "só o gráfico de uma planilha.")
        CaptureKind.SCREEN -> Help("Copia o monitor inteiro, onde estiver o ponteiro do mouse.", example = "mostrar uma mensagem de erro com tudo o que estava aberto.")
        CaptureKind.SCROLL -> Help("Desce a página sozinho e junta tudo numa imagem só.", "Clique na janela da página e não mexa no mouse até terminar. Esc para antes do fim.", "uma conversa ou uma notícia que não cabe na tela.")
    }

val Retouch.help: Help
    get() = when (this) {
        Retouch.REMOVE -> Help("Some com o que você pintar e refaz o fundo com o que há em volta.", "Cubra o objeto inteiro, inclusive a sombra, e solte o botão. Se sobrar um resto, pinte de novo só nele. Vai melhor em fundos como grama, céu, parede e areia.", "tirar um poste, um fio ou uma pessoa ao fundo.")
        Retouch.RESTORE -> Help("Desfaz só onde você pintar; o resto das mudanças continua.", "Escolha na barra se a área volta ao começo ou só perde a última mudança.", "deixar a foto em preto e branco e devolver a cor só à flor.")
        Retouch.BLUR -> Help("Suaviza a área pintada, como se estivesse fora de foco.", "Pinte sobre a área. A Intensidade define o quanto embaça.", "tirar a atenção de algo no fundo da foto.")
        Retouch.PIXELATE -> Help("Troca a área pintada por blocos, para ninguém ler.", "Pinte sobre o que quer esconder. Para dados sigilosos, use a Intensidade alta.", "placa de carro, rosto ou número de documento.")
        Retouch.CLONE -> Help("Copia uma parte da imagem por cima de outra.", "Alt + clique marca de onde copiar; depois pinte onde quer cobrir. Use uma origem de cor e textura parecidas.", "apagar uma lixeira cobrindo com a grama ao lado.")
    }

val BrushKind.help: Help
    get() = when (this) {
        BrushKind.ROUND -> Help("Traço liso, cheio e de borda nítida.", example = "escrever à mão ou desenhar contornos.")
        BrushKind.SOFT -> Help("Traço de borda esfumada, que se mistura ao fundo.", example = "sombras e brilhos suaves.")
        BrushKind.CALLIGRAPHY -> Help("Ponta inclinada à direita: o traço engrossa e afina conforme a direção.", example = "títulos com cara de pena.")
        BrushKind.CALLIGRAPHY_LEFT -> Help("Como a Caligrafia, com a ponta inclinada à esquerda.", example = "letras com o peso do lado oposto.")
        BrushKind.AIRBRUSH -> Help("Borrifa pontinhos de tinta.", "Parado com o botão pressionado, continua borrifando.", "textura de spray ou areia.")
        BrushKind.OIL -> Help("Mostra as cerdas, com tons que variam dentro do traço.", example = "dar cara de pintura a um desenho.")
        BrushKind.CRAYON -> Help("Deixa falhas, como giz sobre papel áspero.", example = "ilustração infantil.")
        BrushKind.MARKER -> Help("Cor translúcida e uniforme, que deixa ver o que está embaixo.", example = "marca-texto amarelo em um documento.")
        BrushKind.NATURAL -> Help("Traço granulado, como grafite no papel.", example = "rascunhos e sombreados.")
        BrushKind.WATERCOLOR -> Help("Manchas suaves que escurecem onde se sobrepõem.", example = "céu e fundos aguados.")
    }

/** Só as formas que pedem explicação; nas outras o desenho já diz tudo. */
val ShapeKind.help: Help?
    get() = when (this) {
        ShapeKind.LINE -> Help("Linha reta.", "Arraste de uma ponta à outra. Shift prende o ângulo.", "sublinhar um título.")
        ShapeKind.ARROW_LINE -> Help("Linha com ponta de seta.", "Comece na cauda e termine onde quer apontar.", "indicar um botão em um tutorial.")
        ShapeKind.CURVE -> Help("Linha que pode ser dobrada em dois pontos.", "Arraste uma linha e depois puxe os dois pontos do meio.", "ligar duas caixas desviando de um texto.")
        ShapeKind.POLYGON -> Help("Forma com os cantos que você marcar.", "Clique em cada canto. Feche no primeiro ponto, com clique duplo ou com Enter.", "contornar um terreno em um mapa.")
        ShapeKind.OVAL -> Help("Elipse ou círculo.", "Arraste; com Shift, sai um círculo perfeito.", "circular um erro em um print.")
        ShapeKind.RECT -> Help("Retângulo ou quadrado.", "Arraste; com Shift, sai um quadrado.", "moldura em volta de um trecho.")
        ShapeKind.CALLOUT_ROUND, ShapeKind.CALLOUT_OVAL -> Help("Balão de fala.", "Desenhe o balão, fixe com Enter e escreva por cima com Texto.", "fala de um personagem.")
        ShapeKind.CALLOUT_CLOUD -> Help("Balão de pensamento.", "Desenhe o balão, fixe com Enter e escreva por cima com Texto.", "o que o personagem está pensando.")
        else -> null
    }

val Look.help: Help
    get() = when (this) {
        Look.VIVID -> Help("Deixa as cores bem mais fortes.", example = "comida, flores e viagens.")
        Look.WARM -> Help("Puxa para o amarelo e o laranja.", example = "dar sensação de fim de tarde.")
        Look.COOL -> Help("Puxa para o azul.", example = "inverno, mar ou madrugada.")
        Look.BRIGHT -> Help("Clareia tudo e abre as sombras.", example = "foto tirada dentro de casa, sem muita luz.")
        Look.PUNCH -> Help("Escurece o escuro e clareia o claro.", example = "foto sem graça de dia nublado.")
        Look.SOFT -> Help("Tira a dureza das sombras e dos brilhos.", example = "retrato tirado no sol forte.")
        Look.FADED -> Help("Clareia os pretos e diminui a cor.", example = "fundo discreto para pôr texto.")
        Look.DRAMA -> Help("Contraste forte com as cores contidas.", example = "tempestade, arquitetura ou esporte.")
        Look.GOLDEN -> Help("Aquece a pele com um tom dourado.", example = "retrato ao ar livre.")
        Look.PEACH -> Help("Tom de pêssego, claro e delicado.", example = "selfie ou foto de bebê.")
        Look.ROSE -> Help("Um rosado leve nas sombras e na pele.", example = "foto de casal ou de maquiagem.")
        Look.PORCELAIN -> Help("Pele clara e uniforme, com pouca cor.", example = "retrato com ar de editorial.")
        Look.STUDIO -> Help("Contraste limpo, com cores naturais.", example = "foto de perfil profissional.")
        Look.BRONZE -> Help("Deixa a pele com tom de sol.", example = "fotos de verão e de academia.")
        Look.SEPIA -> Help("Tom amarronzado de foto antiga.", example = "foto de família com ar de álbum.")
        Look.VINTAGE -> Help("Cores apagadas e levemente amareladas, como filme antigo.", example = "foto com cara de guardada na gaveta.")
        Look.INSTANT -> Help("Sombras azuladas e brancos creme, como a foto que sai na hora da câmera.", example = "lembrança de festa.")
        Look.SEVENTIES -> Help("Laranja e marrom, com os pretos lavados.", example = "foto com cara dos anos 70.")
        Look.EIGHTIES -> Help("Cores fortes com sombras arroxeadas.", example = "festa temática dos anos 80.")
        Look.NINETIES -> Help("Contraste de filme revelado na loja, com sombras esverdeadas.", example = "foto de amigos com cara dos anos 90.")
        Look.COLORFILM -> Help("Cores cheias e luzes amareladas, como um bom filme fotográfico.", example = "viagem e rua.")
        Look.EXPIRED -> Help("Sombras roxas e cores gastas, como filme fora da validade.", example = "foto artística, com defeito de propósito.")
        Look.TEAL_ORANGE -> Help("Sombras azuladas e luzes alaranjadas, o visual mais comum do cinema.", example = "pessoa em destaque numa cidade à noite.")
        Look.ACTION -> Help("Contraste pesado e cores secas.", example = "carros, esporte e treino.")
        Look.SUSPENSE -> Help("Pouca cor, com um verde azulado frio.", example = "corredor vazio ou rua deserta.")
        Look.NIGHT -> Help("Escurece e deixa azul: uma foto de dia parece tirada à noite.", example = "cena noturna sem precisar esperar anoitecer.")
        Look.WESTERN -> Help("Poeira, sol forte e tons de terra.", example = "estrada, sítio e cavalo.")
        Look.DIGITAL -> Help("Tinge tudo de verde, como tela de computador antigo.", example = "foto de tecnologia.")
        Look.SCIFI -> Help("Sombras violeta e luzes em ciano.", example = "prédios modernos e luzes da cidade.")
        Look.ROMANCE -> Help("Luz macia com um rosado quente.", example = "casamento e ensaio de casal.")
        Look.GRAY -> Help("Tira toda a cor e mantém os tons de cinza.", example = "retrato clássico ou economizar tinta ao imprimir.")
        Look.NOIR -> Help("Preto e branco de contraste forte.", example = "cena noturna dramática.")
        Look.SILVER -> Help("Preto e branco com um brilho metálico frio.", example = "arquitetura e joias.")
        Look.CHARCOAL -> Help("Preto e branco escuro, com sombras fechadas.", example = "rosto marcante com luz de lado.")
        Look.MIST -> Help("Preto e branco claro, sem pretos profundos.", example = "paisagem com neblina.")
        Look.RED_FILTER -> Help("Preto e branco que escurece o azul: o céu fica quase preto e as nuvens saltam.", example = "paisagem com nuvens.")
        Look.GREEN_FILTER -> Help("Preto e branco que dá mais detalhe à pele.", example = "retrato com ar de foto de estúdio antiga.")
        Look.SELENIUM -> Help("Preto e branco com sombras levemente arroxeadas, como cópia de museu.", example = "foto para pôr na parede.")
        Look.SUNSET -> Help("Laranja e rosa de sol baixo.", example = "praia ou cidade no fim do dia.")
        Look.DAWN -> Help("Sombras lilás e luz clara de começo de dia.", example = "montanha, lago e neblina.")
        Look.FOREST -> Help("Realça os verdes e fecha as sombras.", example = "trilha, jardim e plantas.")
        Look.BEACH -> Help("Azul do mar mais vivo e areia clara.", example = "praia e piscina.")
        Look.AUTUMN -> Help("Leva os verdes para o amarelo e o laranja.", example = "folhas, parque e campo.")
        Look.ICE -> Help("Quase sem cor, com um tom azulado bem claro.", example = "paisagem de neve.")
        Look.DEEP_SKY -> Help("Azuis profundos e cores cheias.", example = "céu aberto com nuvens brancas.")
        Look.APPETITE -> Help("Aquece e dá vida às cores do prato.", example = "pizza, bolo e churrasco.")
        Look.FRESH -> Help("Claro e levemente verde.", example = "salada, fruta e suco.")
        Look.COFFEE -> Help("Tons de marrom e creme.", example = "café, pão e livro.")
        Look.RUSTIC -> Help("Contraste forte com cores de madeira.", example = "mesa posta e comida caseira.")
        Look.CYANOTYPE -> Help("Azul e branco, como as primeiras cópias fotográficas.", example = "folhas, flores e desenhos técnicos.")
        Look.WINE -> Help("Do vinho escuro ao rosa claro.", example = "capa de playlist ou convite.")
        Look.EMERALD -> Help("Do verde escuro ao creme.", example = "cartaz de natureza.")
        Look.NEON -> Help("Roxo e rosa, como letreiro de bar.", example = "foto de festa ou show.")
        Look.SOLAR -> Help("Azul nas sombras e amarelo nas luzes.", example = "cartaz chamativo.")
        Look.POP -> Help("Cores no limite, com contraste alto.", example = "brinquedos, grafite e desenho.")
        Look.LILAC -> Help("Um véu lilás por cima das cores.", example = "flores e foto de sonho.")
        Look.SWAP -> Help("Troca o vermelho pelo azul: a pele fica azulada e o céu, alaranjado.", example = "efeito de outro planeta.")
        Look.INVERT -> Help("Troca cada cor pela oposta, como um negativo.", example = "ver um negativo de filme digitalizado.")
    }

val LookGroup.help: Help
    get() = when (this) {
        LookGroup.BASIC -> Help("Para melhorar qualquer foto na hora.", example = "clarear, aquecer ou dar contraste.")
        LookGroup.PORTRAIT -> Help("Feitos para pele e rosto.", example = "selfie e foto de perfil.")
        LookGroup.FILM -> Help("Imitam foto revelada de outras épocas.", example = "lembranças com cara dos anos 70, 80 ou 90.")
        LookGroup.CINEMA -> Help("Cores usadas em filmes e séries.", example = "dar clima a uma foto de rua.")
        LookGroup.MONO -> Help("Vários jeitos de tirar a cor, do mais leve ao mais escuro.", example = "retrato clássico.")
        LookGroup.NATURE -> Help("Para céu, mar, mato e montanha.", example = "fotos de viagem.")
        LookGroup.FOOD -> Help("Para pratos, bebidas e mesa.", example = "cardápio ou post de receita.")
        LookGroup.CREATIVE -> Help("Cores que não existem na cena, para cartaz e arte.", example = "capa de playlist.")
    }

val Effect.help: Help
    get() = when (this) {
        Effect.BLUR -> Help("Embaça a imagem, ou só a parte selecionada.", "Raio maior, mais embaçado.", "selecionar o fundo e desfocar para destacar a pessoa.")
        Effect.SHARPEN -> Help("Realça as bordas e os detalhes.", "Vá aos poucos: demais cria contornos e ruído.", "foto levemente sem foco ou reduzida.")
        Effect.PIXELATE -> Help("Transforma a imagem, ou a seleção, em blocos.", "Para esconder só um ponto, selecione antes ou use Retoque.", "censurar um trecho de um print.")
        Effect.GLOW -> Help("Espalha um brilho macio em volta das partes claras.", example = "noivos, velas e luzes de Natal.")
        Effect.MINIATURE -> Help("Desfoca em cima e embaixo e reforça as cores: a cena parece uma maquete.", example = "rua ou estádio fotografado do alto.")
        Effect.LEAK -> Help("Manchas de luz laranja nas bordas, como câmera velha com fresta.", example = "foto de viagem com ar antigo.")
        Effect.COMIC -> Help("Contorna as formas de preto e simplifica as cores, como quadrinho.", "Intensidade maior, mais contornos.", "transformar um amigo em personagem.")
        Effect.HALFTONE -> Help("Refaz a imagem com bolinhas de tinta, como jornal ou gibi impresso.", example = "cartaz com cara de impresso antigo.")
        Effect.GLITCH -> Help("Separa o vermelho e o azul para os lados, como sinal de TV falhando.", example = "capa de música eletrônica.")
        Effect.VIGNETTE -> Help("Escurece os cantos e leva o olhar ao centro.", example = "retratos e pratos de comida.")
        Effect.GRAIN -> Help("Acrescenta grãos finos, como filme fotográfico.", example = "combinar com o filtro Noir.")
        Effect.POSTERIZE -> Help("Reduz a quantidade de tons e cria áreas chapadas.", example = "foto com cara de cartaz.")
        Effect.SKETCH -> Help("Converte a foto em um desenho a lápis.", "Detalhe controla quantos traços aparecem.", "transformar o retrato do pet em esboço.")
        Effect.EMBOSS -> Help("Faz a imagem parecer entalhada em uma superfície.", example = "logotipo com aspecto de metal gravado.")
    }

val LayerBlend.help: Help
    get() = when (this) {
        LayerBlend.NORMAL -> Help("A camada cobre o que está embaixo.", "Use a opacidade ao lado para deixar ver através dela.")
        LayerBlend.MULTIPLY -> Help("Escurece: o branco some e o preto fica.", example = "sombras, ou uma assinatura escaneada em papel branco.")
        LayerBlend.SCREEN -> Help("Clareia: o preto some e o branco fica.", example = "fogos, fumaça ou luz sobre fundo preto.")
        LayerBlend.OVERLAY -> Help("Aumenta o contraste e mistura as cores com a imagem de baixo.", example = "textura de papel sobre uma foto.")
        LayerBlend.DARKEN -> Help("Em cada ponto, fica o tom mais escuro das duas camadas.", example = "texto escuro escaneado sobre outra imagem.")
        LayerBlend.LIGHTEN -> Help("Em cada ponto, fica o tom mais claro das duas camadas.", example = "juntar fotos de estrelas.")
        LayerBlend.SOFT_LIGHT -> Help("Tinge e ilumina de leve, sem perder os detalhes.", example = "um degradê laranja para luz de fim de tarde.")
        LayerBlend.HARD_LIGHT -> Help("Como Sobrepor, só que quem manda é a camada de cima.", example = "luz colorida intensa, de palco.")
        LayerBlend.COLOR_DODGE -> Help("Clareia com força e estoura os brilhos.", example = "reflexos e luzes de neon.")
        LayerBlend.COLOR_BURN -> Help("Escurece com força e deixa as cores carregadas.", example = "céu dramático.")
        LayerBlend.DIFFERENCE -> Help("Mostra o quanto as duas camadas são diferentes; onde são iguais, fica preto.", example = "achar o que mudou entre dois prints.")
        LayerBlend.HUE -> Help("Aplica só o matiz da camada; a luz e a força da cor vêm de baixo.", example = "trocar a cor de uma camiseta.")
        LayerBlend.SATURATION -> Help("Aplica só a força da cor da camada.", example = "pintar de cinza para deixar uma parte em preto e branco.")
        LayerBlend.COLOR -> Help("Aplica a cor da camada e mantém a luz de baixo.", example = "colorir uma foto em preto e branco.")
        LayerBlend.LUMINOSITY -> Help("Aplica só o claro e escuro da camada; a cor vem de baixo.", example = "ajustar a luz sem mudar as cores.")
    }

val Depth.help: Help
    get() = when (this) {
        Depth.EIGHT -> Help("O padrão das imagens comuns: 256 tons por cor.", example = "JPG, redes sociais e documentos.")
        Depth.SIXTEEN -> Help("Muito mais tons por cor, para degradês sem faixas.", "Ocupa mais memória. Salve em JPEG XL, PNG ou TIFF para manter.", "céu em degradê ou foto que ainda vai receber muitos ajustes.")
    }

val Resample.help: Help
    get() = when (this) {
        Resample.BEST -> Help("O melhor resultado para fotos, ao reduzir e ao ampliar.", "Na dúvida, use este.")
        Resample.BILINEAR -> Help("Mais simples e um pouco mais suave.", example = "ampliar sem realçar contornos.")
        Resample.PIXELS -> Help("Repete os pixels, sem misturar cores.", example = "ampliar pixel art ou um QR code com os quadradinhos nítidos.")
    }

val ImageFormat.help: Help
    get() = when (this) {
        ImageFormat.JXL -> Help("O sucessor do JPG: arquivo menor com a mesma qualidade.", "Alguns programas e sites ainda não abrem.", "guardar o álbum de fotos ocupando menos espaço.")
        ImageFormat.AVIF -> Help("Arquivos muito pequenos, que os navegadores atuais abrem.", example = "fotos de um site que precisa carregar rápido.")
        ImageFormat.HEIC -> Help("O formato das fotos do iPhone.", "Salvar depende das extensões HEIF e HEVC da Microsoft Store.", "mandar fotos para quem usa iPhone.")
        ImageFormat.WEBP -> Help("Leve e com transparência, aceito em praticamente todo site.", example = "imagens de loja virtual.")
        ImageFormat.PNG -> Help("Não perde nada e guarda a transparência.", "Para fotos, o arquivo fica grande.", "prints, logotipos e desenhos.")
        ImageFormat.JPEG -> Help("O mais conhecido: abre em qualquer aparelho.", "Perde um pouco de qualidade e não guarda transparência.", "mandar uma foto por e-mail.")
        ImageFormat.TIFF -> Help("Sem perda, pedido por gráficas e arquivos.", example = "enviar a arte para impressão profissional.")
        ImageFormat.PSD -> Help("Abre no Photoshop, com as camadas já juntadas.", example = "entregar a imagem a quem trabalha com Photoshop.")
        ImageFormat.BMP -> Help("Sem compressão: arquivo grande, mas aceito por programas antigos.", example = "um sistema antigo que só lê BMP.")
        ImageFormat.GIF -> Help("No máximo 256 cores. Aqui, salva uma imagem parada.", example = "desenho simples para um site antigo.")
        ImageFormat.JP2 -> Help("Parente do JPG usado em acervos digitais e no cinema.", example = "bibliotecas que exigem JPEG 2000.")
        ImageFormat.EXR -> Help("Guarda muita informação de luz.", example = "programas de efeitos visuais e 3D.")
        ImageFormat.ICO -> Help("Ícone do Windows, com vários tamanhos no mesmo arquivo.", "Comece de uma imagem quadrada.", "o ícone de um atalho ou programa.")
        ImageFormat.TGA -> Help("Formato de texturas, com transparência.", example = "jogos e programas 3D antigos.")
        ImageFormat.QOI -> Help("Sem perda e muito rápido de abrir e gravar.", example = "programas próprios que leem muitas imagens.")
    }

val DocFormat.help: Help
    get() = when (this) {
        DocFormat.PDF -> Help("Fica igual em qualquer aparelho e é aceito em todo lugar.", "Também pode sair pesquisável, com o texto selecionável.", "enviar um comprovante ou documento.")
        DocFormat.DOCX -> Help("Documento do Word, com a imagem, o texto reconhecido ou os dois.", example = "corrigir o texto de uma página fotografada.")
        DocFormat.ODT -> Help("O documento do LibreOffice, que o Google Docs também abre.", example = "editar sem ter o Word.")
        DocFormat.PPTX -> Help("Apresentação com uma imagem por slide.", example = "abrir várias fotos e gerar os slides de uma vez.")
        DocFormat.RTF -> Help("Texto formatado simples, que quase todo editor abre.", example = "programas antigos.")
        DocFormat.HTML -> Help("Página que abre no navegador, com a imagem dentro do próprio arquivo.", example = "mandar uma página sem arquivos soltos.")
        DocFormat.TXT -> Help("Só o texto lido da imagem, sem formatação.", example = "passar uma receita fotografada para o celular.")
    }

val TextMode.help: Help
    get() = when (this) {
        TextMode.IMAGE -> Help("Cada imagem vira uma página. O texto não pode ser editado.", example = "fotos, desenhos e comprovantes.")
        TextMode.IMAGE_TEXT -> Help("Mantém a imagem e acrescenta o texto que o Windows reconheceu nela.", "Confira o resultado: letra ruim ou foto torta causam erros.", "contrato escaneado em que você quer buscar palavras.")
        TextMode.TEXT -> Help("Deixa a imagem de fora e entrega só o texto, para você corrigir.", example = "reaproveitar uma página de livro.")
    }

val Scaling.help: Help
    get() = when (this) {
        Scaling.FIT -> Help("A imagem aparece inteira, do maior tamanho que couber.")
        Scaling.FILL -> Help("A imagem cobre a página toda; o que passar das bordas é cortado.", example = "foto sem faixa branca.")
        Scaling.ORIGINAL -> Help("Usa o tamanho real, calculado pela resolução (dpi) da imagem.", example = "um molde que precisa sair na medida certa.")
        Scaling.PERCENT -> Help("Você escolhe a escala em relação ao tamanho real.", example = "50% para sair com metade da largura.")
        Scaling.POSTER -> Help("Divide a imagem em várias folhas para montar um cartaz.", example = "2 × 2 folhas A4 formam um cartaz perto do tamanho A2.")
    }

val Orientation.help: Help
    get() = when (this) {
        Orientation.AUTO -> Help("Escolhe em pé ou deitada conforme o formato da imagem.")
        Orientation.PORTRAIT -> Help("Folha em pé, mais alta que larga.")
        Orientation.LANDSCAPE -> Help("Folha deitada, mais larga que alta.")
    }

val Paper.help: Help
    get() = when (this) {
        Paper.A4 -> Help("21 × 29,7 cm, a folha comum no Brasil.")
        Paper.A3 -> Help("29,7 × 42 cm, o dobro da A4.", "A impressora precisa aceitar esse papel.")
        Paper.A5 -> Help("14,8 × 21 cm, metade da A4.", example = "folhetos.")
        Paper.LETTER -> Help("21,6 × 27,9 cm, padrão nos Estados Unidos.")
        Paper.LEGAL -> Help("21,6 × 35,6 cm, mais comprida que a Carta.")
        Paper.PHOTO_10X15 -> Help("O tamanho mais comum de foto revelada.")
        Paper.PHOTO_13X18 -> Help("Foto um pouco maior, boa para porta-retrato.")
        Paper.IMAGE -> Help("A página fica do tamanho da imagem.", example = "PDF só para ver na tela.")
    }

val ThemeMode.help: Help
    get() = when (this) {
        ThemeMode.SYSTEM -> Help("Segue o Windows: claro ou escuro conforme a sua configuração.")
        ThemeMode.LIGHT -> Help("Tema claro, em tons de marfim e gelo.")
        ThemeMode.DARK -> Help("Tema escuro, mais confortável à noite.")
    }

/** Explicações de menus, botões e controles, pelo rótulo sem atalho nem reticências. */
object Guide {
    private val strip = Regex(""" \([^()]*(\([^()]*\))?[^()]*\)$""")

    /** "Salvar (Ctrl+S)" vira "Salvar"; "Desfazer: Pincel" também acha "Desfazer". */
    fun name(label: String) = label.removeSuffix("…").replace(strip, "").removeSuffix("…")
    fun shortcut(label: String) = strip.find(label)?.value?.trim()?.removeSurrounding("(", ")").orEmpty()
    operator fun get(label: String): Help? = name(label).let { texts[it] ?: texts[it.substringBefore(":")] }

    /** Para os testes: todas as explicações, pelo rótulo. */
    internal val every: Map<String, Help> get() = texts

    /** Para os testes: cada item mostrado e se ele tem explicação. */
    internal var onHint: ((String, Boolean) -> Unit)? = null

    private val texts: Map<String, Help> = buildMap {
        // Arquivo
        put("Novo", Help("Começa uma imagem em branco.", "Escolha o tamanho, a cor do fundo e 8 ou 16 bits.", "1080 × 1080 transparente para um post."))
        put("Nova imagem", getValue("Novo"))
        put("Abrir", Help("Abre fotos, RAW de câmera, SVG, PDF e projetos, cada um em uma aba.", "Também funciona arrastar os arquivos para a janela.", "abrir três fotos e copiar de uma para a outra."))
        put("Digitalizar", Help("Traz a imagem direto do scanner ligado ao computador.", example = "escanear um recibo e exportar em PDF."))
        put("Capturar a tela", Help("Copia o que está na tela para uma aba nova, pronto para marcar.", "Pega uma parte, uma janela, o monitor inteiro ou uma página comprida que rola.", "fazer um passo a passo com setas e números."))
        put("Capturar", Help("Esconde o Dionisio e começa a captura."))
        put("Esperar antes", Help("Dá um tempo antes de copiar a tela.", example = "abrir um menu que some quando você clica em outro lugar."))
        put("Limitar o tamanho do arquivo", Help("Você diz o tamanho máximo e o Dionisio acha a melhor qualidade que cabe.", "Se nem assim couber, diminui as medidas do arquivo e avisa. A imagem aberta não muda.", "um site que só aceita fotos de até 200 KB."))
        put("Salvar", Help("Grava as alterações no mesmo arquivo.", "Com camadas, use o formato .dionisio para continuar editando depois."))
        put("Salvar como", Help("Grava com outro nome, pasta ou formato, com qualidade e tamanho final à vista.", "Para ocupar menos, JPEG XL. Para abrir em qualquer lugar, JPG ou PNG.", "transformar uma foto HEIC do iPhone em JPG."))
        put("Exportar documento", Help("Cria PDF, Word, LibreOffice, PowerPoint e outros a partir da imagem.", "Escolha só a imagem, imagem com texto ou só o texto reconhecido.", "a foto de um contrato vira um Word que você pode corrigir."))
        put("PDF, Word e outros documentos", getValue("Exportar documento"))
        put("Imprimir", Help("Imprime com prévia do papel, das margens e da escala.", "No modo pôster, a imagem se divide em várias folhas.", "foto 10 × 15 ou um cartaz em quatro folhas A4."))
        put("Converter vários arquivos", Help("Converte muitas imagens de uma vez para o mesmo formato.", "Os originais não são alterados.", "200 JPGs em JPEG XL, para ocupar menos espaço."))
        put("Papel de parede: preencher", Help("Usa a imagem na área de trabalho, cobrindo a tela toda.", "As sobras nas bordas ficam de fora."))
        put("Papel de parede: centralizar", Help("Usa a imagem no meio da área de trabalho, no tamanho original.", example = "um logotipo pequeno."))
        put("Papel de parede: lado a lado", Help("Repete a imagem até cobrir a área de trabalho.", example = "estampas e texturas."))
        put("Propriedades da imagem", Help("Mostra os dados do arquivo e da imagem, como tamanho e resolução.", example = "conferir se a foto serve para impressão."))
        put("Preferências", Help("Tema, réguas, explicações, atualização e programa padrão."))
        put("Fechar imagem", Help("Fecha a aba atual. Se houver alterações, pergunta se quer salvar."))
        // Editar
        put("Menu", Help("Todas as funções do aplicativo, as preferências e o Sobre.", "Toque num grupo para abrir a lista dele ou procure pelo nome."))
        put("Fechar o menu", Help("Volta para a imagem."))
        put("Imagens abertas", Help("Cada imagem aberta fica nesta lista. O ponto azul avisa que há algo para salvar.", "Toque para ver a lista e trocar de imagem."))
        put("Cores, camadas e histórico", Help("Abre o painel com as cores, as camadas e a lista de alterações.", "Toque de novo para fechar e ver mais da imagem."))
        put("Ajustar à tela", Help("Mostra a imagem inteira na tela.", example = "voltar depois de aproximar um detalhe."))
        put("Fotografar documento", Help("Abre a câmera e traz a foto para editar.", "Depois use Endireitar documento para corrigir a perspectiva.", "fotografar um recibo e exportar em PDF."))
        put("Fotografar", Help("Abre a câmera e traz a foto para editar.", example = "fotografar um documento e endireitar."))
        put("Compartilhar", Help("Manda a imagem para outro aplicativo: WhatsApp, e-mail, Drive.", "Sai em JPEG, ou em PNG quando há transparência."))
        put("Usar como papel de parede", Help("Coloca a imagem como fundo da tela do celular."))
        put("Explicações ao tocar e segurar", Help("Liga ou desliga estes cartões. Desligados, aparece só o nome."))
        put("Seleção nova", Help("Cada seleção feita substitui a anterior."))
        put("Somar à seleção", Help("A próxima área marcada entra junto com a que já existe.", example = "marcar dois rostos ao mesmo tempo."))
        put("Tirar da seleção", Help("A próxima área marcada sai da seleção.", example = "selecionar uma moldura sem o miolo."))
        put("Mover uma cópia", Help("Ao arrastar a seleção, o original fica no lugar e uma cópia vai junto.", example = "repetir um enfeite pela imagem."))
        put("Proporção presa", Help("Formas saem quadradas ou redondas, linhas ficam em ângulos retos e o corte mantém a proporção.", example = "um círculo perfeito."))
        put("Linha reta", Help("O traço sai reto e o próximo começa onde o anterior parou.", example = "contornar uma placa com linhas retas."))
        put("Marcar origem", Help("O próximo toque marca de onde o clone copia. Depois, pinte onde quer cobrir.", example = "cobrir um fio no céu com um pedaço de céu limpo."))
        put("Desfazer", Help("Volta a última alteração.", "Para voltar várias de uma vez, clique na etapa no Histórico."))
        put("Refazer", Help("Repete o que você acabou de desfazer."))
        put("Recortar", Help("Tira a parte selecionada e guarda na área de transferência.", "Ctrl+V cola em outro lugar, aba ou programa."))
        put("Copiar", Help("Copia a parte selecionada da camada ativa; sem seleção, a camada inteira.", example = "colar um pedaço da imagem no Word ou no WhatsApp."))
        put("Copiar todas as camadas", Help("Copia o resultado visível, com todas as camadas juntas.", example = "colar a montagem pronta em um e-mail."))
        put("Colar", Help("Põe a imagem copiada sobre a atual, solta para mover e ajustar.", "Enter fixa e Esc descarta.", "tirar um print e colar aqui para marcar."))
        put("Colar como nova imagem", Help("Abre a imagem copiada em uma aba nova.", example = "editar um print sem criar arquivo antes."))
        put("Inserir imagem de um arquivo", Help("Põe um arquivo de imagem sobre a atual, solto para mover e ajustar.", example = "colocar o logotipo no canto da foto."))
        put("Selecionar tudo", Help("Marca a imagem inteira.", example = "copiar tudo com Ctrl+C."))
        put("Inverter seleção", Help("Seleciona o que estava de fora e solta o que estava marcado.", example = "marcar a pessoa, inverter e desfocar só o fundo."))
        put("Inverter", getValue("Inverter seleção"))
        put("Tirar seleção", Help("Desmarca a área. A imagem não muda.", "Desfazer, logo depois de marcar, faz o mesmo."))
        put("Apagar seleção", Help("Apaga a parte marcada da camada ativa.", "Na camada Fundo, o lugar recebe a Cor 2; nas outras, fica transparente."))
        put("Limpar a camada", Help("Apaga a seleção ou, sem seleção, todo o conteúdo da camada ativa.", "As outras camadas continuam iguais."))
        // Imagem
        put("Redimensionar", Help("Muda o tamanho da imagem inteira, em pixels ou porcentagem.", "Reduzir mantém boa qualidade; ampliar muito deixa a foto borrada.", "50% para mandar por e-mail."))
        put("Tamanho da tela", Help("Aumenta ou diminui a área de desenho sem esticar a imagem.", "Escolha de que lado fica o espaço novo.", "criar uma moldura ou espaço para um texto."))
        put("Cortar na seleção", Help("Mantém só a parte marcada e descarta o resto.", "Com a seleção livre, o lado de fora do contorno fica transparente.", "recortar um objeto de um print."))
        put("Girar 90° à direita", Help("Gira um quarto de volta no sentido do relógio.", "Se houver um objeto solto, gira só ele.", "foto que saiu deitada."))
        put("Girar 90° à esquerda", Help("Gira um quarto de volta no sentido contrário ao do relógio.", "Se houver um objeto solto, gira só ele.", "página escaneada de lado."))
        put("Girar 180°", Help("Vira de cabeça para baixo.", example = "documento escaneado ao contrário."))
        put("Inverter na horizontal", Help("Espelha da esquerda para a direita.", example = "selfie em que o texto saiu ao contrário."))
        put("Inverter na vertical", Help("Espelha de cima para baixo.", example = "criar um reflexo na água com uma camada duplicada."))
        put("Girar e inclinar", Help("Gira em qualquer ângulo e inclina na horizontal ou na vertical.", "A prévia acompanha os controles.", "2° para nivelar o horizonte."))
        put("Apagar objeto", Retouch.REMOVE.help)
        put("Endireitar documento", Tool.STRAIGHTEN.help)
        put("Endireitar", Help("Aplica: a folha marcada passa a ocupar a imagem inteira, reta.", "Enter faz o mesmo."))
        put("Achar a folha", Help("Procura a folha na foto e leva os quatro pontos até os cantos dela.", "Funciona melhor com papel claro sobre mesa escura."))
        put("Formato da folha", Help("Define a proporção da página pronta.", "Medida da folha calcula pelos cantos. Se sair esticada, escolha A4.", "contratos e boletos: A4 em pé."))
        put("Próximo número", Help("O número que o próximo clique vai colocar.", example = "continuar do 5 em outra imagem."))
        put("Recomeçar do 1", Help("Volta a contagem para o número 1."))
        put("Voltar ao começo", Help("A área pintada volta a ser como era quando a imagem abriu.", "Se a imagem foi cortada, girada ou mudou de tamanho, volta ao que era logo depois disso."))
        put("Voltar a última mudança", Help("A área pintada perde só a última mudança feita.", example = "tirar o último filtro do rosto e mantê-lo no resto."))
        put("Guardar como ajuste à parte", Help("O ajuste fica numa camada por cima e a foto não é alterada.", "Dê dois cliques nele, em Camadas, para mudar ou retirar quando quiser. Desligado, muda os pixels da foto.", "clarear hoje e achar demais amanhã."))
        put("Retirar este ajuste", Help("Apaga o ajuste: a foto volta a ser como era sem ele."))
        put("Mudar o ajuste", Help("Reabre os controles deste ajuste, do jeito que você deixou."))
        put("Mudar o texto", Help("Reabre o texto para trocar palavras, fonte, tamanho ou cor."))
        put("Remover fundo", Help("Reconhece a pessoa ou o objeto principal e apaga todo o resto.", "Roda no seu computador, sem internet, e leva alguns segundos. Se sumir algo que devia ficar, pinte por cima com o Pincel de desfazer, em Retoque.", "foto de perfil ou produto para vender."))
        put("Remover fundo de cor lisa", Help("Deixa transparente o fundo de cor parecida que encosta nas bordas.", "Funciona melhor com fundo liso. A Tolerância da varinha mágica controla o alcance.", "produto fotografado em fundo branco."))
        put("Reconhecer texto", Help("Lê o texto da imagem e permite corrigir, copiar, salvar em TXT ou criar um Word.", "Usa o Windows, sem internet. Com uma seleção, lê só aquela parte.", "copiar o código de uma foto de boleto."))
        // Camada
        put("Nova camada", Help("Cria uma folha transparente por cima, para desenhar sem mexer no que está embaixo.", example = "escrever em outra camada e mudar de ideia depois."))
        put("Duplicar camada", Help("Faz uma cópia da camada ativa logo acima dela.", example = "testar um filtro na cópia e comparar com a original."))
        put("Excluir camada", Help("Remove a camada ativa com tudo o que está nela.", "Para só esconder, use o olho ao lado do nome."))
        put("Subir camada", Help("Põe a camada ativa na frente da próxima.", example = "trazer o texto para a frente da foto."))
        put("Descer camada", Help("Põe a camada ativa atrás da anterior.", example = "deixar uma sombra atrás do objeto."))
        put("Mesclar com a de baixo", Help("Junta a camada ativa com a de baixo em uma só.", "Depois disso, as duas não podem mais ser editadas em separado."))
        put("Achatar imagem", Help("Junta todas as camadas em uma.", "Guarde antes um projeto .dionisio se quiser manter as camadas."))
        put("Ocultar", Help("Esconde a camada sem apagar. Clique de novo para mostrar.", example = "comparar a imagem com e sem o texto."))
        put("Mostrar", Help("Volta a mostrar a camada."))
        put("Histórico", Help("Lista cada alteração feita, da mais nova para a mais antiga.", "Clique em uma etapa para voltar a ela; Refazer leva de volta."))
        // Ajustes
        put("Cor e luz", Help("Reúne exposição, brilho, contraste, saturação, temperatura e matiz, com prévia ao vivo.", "Com uma seleção, muda só aquela parte. O gráfico mostra dos tons escuros aos claros.", "salvar uma foto que saiu escura ou amarelada."))
        put("Filtros", Help("Mais de 50 estilos prontos, com miniaturas da sua própria imagem.", "Escolha uma categoria, depois o estilo, e regule a Intensidade.", "Sépia para uma foto antiga."))
        put("Níveis automáticos", Help("Estica os tons para o mais escuro virar preto e o mais claro, branco.", "É um clique só. Se exagerar, Ctrl+Z.", "foto lavada, tirada com neblina."))
        put("Inverter cores", Help("Troca cada cor pela oposta.", example = "deixar um documento com fundo escuro."))
        put("Exposição", Help("Clareia ou escurece como se a câmera recebesse mais ou menos luz.", example = "foto feita contra a luz."))
        put("Brilho", Help("Soma ou tira luz por igual em todos os tons.", example = "clarear um pouco um print escuro."))
        put("Contraste", Help("Afasta ou aproxima os claros dos escuros.", example = "dar vida a uma foto sem graça."))
        put("Saturação", Help("Força das cores: à esquerda, cinza; à direita, cores vivas.", example = "realçar flores e comida."))
        put("Temperatura", Help("À esquerda, mais azul; à direita, mais laranja.", example = "corrigir foto amarelada por lâmpada."))
        put("Tonalidade", Help("Equilibra entre verde e magenta.", example = "tirar o esverdeado de luz fluorescente."))
        put("Matiz", Help("Gira todas as cores pela roda de cores.", example = "testar outras cores em uma estampa."))
        put("Sem filtro", Help("Deixa a foto como era, sem filtro nenhum.", "Escolher de novo o mesmo filtro também tira."))
        put("Tirar filtro", Help("Remove o filtro e devolve as cores que a foto tinha antes.", "Funciona mesmo depois de aplicar."))
        put("Tirar efeito", Help("Desiste do efeito escolhido e volta à lista, com a foto como estava."))
        put("Todas as ferramentas", Help("Mostra todas as ferramentas juntas, com o nome de cada uma."))
        put("Funções da imagem", Help("Cortar, girar, mudar o tamanho, tirar o fundo, apagar objetos e ler o texto da foto."))
        put("Procurar uma função", Help("Escreva o que você quer fazer e toque no resultado.", example = "escreva fundo para achar Remover fundo."))
        put("Efeitos", Help("Transformam a foto: desfoque, brilho, quadrinhos, pontos de jornal e outros.", "Use um por vez: clique em Aplicar antes de escolher outro para somar os dois.", "brilho difuso e, por cima, granulado."))
        // Galeria (celular)
        put("Galeria", Help("Todas as fotos do aparelho, das mais novas para as mais antigas.", "Toque numa foto para abrir."))
        put("Álbuns", Help("Mostra só um álbum: Câmera, Capturas de tela, WhatsApp e outros."))
        put("Marcar várias", Help("Deixa escolher mais de uma foto antes de abrir.", "Toque em cada foto e depois em Abrir."))
        put("Procurar em arquivos", Help("Abre o seletor de arquivos do Android.", "Use para Drive, cartão de memória, PDF, PSD, JPEG XL e projetos do Dionisio.", "um PDF que chegou por e-mail."))
        put("Permitir acesso às fotos", Help("O Android pergunta se o Dionisio pode ver as suas fotos.", "Escolha Permitir tudo para ver a galeria inteira. As fotos não saem do aparelho."))
        put("Liberar todas as fotos", getValue("Permitir acesso às fotos"))
        put("Fechar a galeria", Help("Volta sem abrir nenhuma foto."))
        put("Salvar cópia na galeria", Help("Guarda o resultado como foto nova, no álbum Dionisio. A original não muda.", "Sai em JPEG, ou em PNG quando há transparência."))
        put("Intensidade", Help("Quanto do efeito é aplicado.", "Comece baixo e suba aos poucos."))
        // Exibir
        put("Ampliar", Help("Aproxima a visão. A imagem não muda."))
        put("Reduzir", Help("Afasta a visão. A imagem não muda."))
        put("Tamanho real", Help("Mostra a imagem em 100%: um pixel da imagem para um da tela.", example = "conferir a nitidez de verdade."))
        put("100%", getValue("Tamanho real"))
        put("Ajustar à janela", Help("Mostra a imagem inteira, do tamanho que couber."))
        put("Réguas", Help("Mostra medidas em pixels em volta da imagem.", example = "alinhar um texto a 100 px da borda."))
        put("Grade de pixels", Help("Desenha linhas entre os pixels a partir de 800% de zoom.", example = "editar ícones e pixel art."))
        put("Painel lateral", Help("Mostra ou esconde cores, camadas e histórico.", example = "ganhar espaço em uma tela pequena."))
        put("Tela cheia", Help("Mostra só a imagem. Esc volta ao normal."))
        ThemeMode.entries.forEach { put("Tema: ${it.label}", it.help) }
        // Ajuda
        put("Atalhos do teclado", Help("Lista todos os atalhos do aplicativo."))
        put("Verificar atualização", Help("Consulta no GitHub se há uma versão mais nova."))
        put("Explicações ao passar o mouse", Help("Liga ou desliga estes cartões. Desligados, aparecem só o nome e o atalho."))
        // Controles
        put("Trocar as cores", Help("A Cor 1 passa a ser a Cor 2, e a Cor 2 passa a ser a Cor 1."))
        put("Guardar a cor atual", Help("Guarda a cor para usar de novo, mesmo depois de fechar o aplicativo.", example = "as cores da sua marca."))
        put("Cor 1 e Cor 2", Help("A Cor 1 sai no botão esquerdo do mouse e a Cor 2, no direito.", "A Cor 2 também preenche as formas e o espaço novo do Fundo. Clique em uma para mudar; X troca as duas."))
        put("Tamanho", Help("Largura do traço, em pixels.", "Digite o valor ou use as teclas [ e ]."))
        put("Contorno", Help("Espessura da linha da forma, em pixels."))
        put("Opacidade", Help("Em 100%, a tinta cobre tudo; abaixo disso, deixa ver o que está embaixo.", "Vale para o traço inteiro, mesmo quando ele passa duas vezes no mesmo lugar."))
        put("Tolerância", Help("O quanto uma cor pode ser diferente e ainda ser incluída.", "Baixa pega só a cor exata; alta inclui tons vizinhos.", "aumente em um céu com degradê."))
        put("Só área contínua", Help("Ligado, pega apenas a área encostada no ponto clicado.", "Desligado, pega essa cor na imagem inteira.", "desligue para marcar todas as letras pretas de uma vez."))
        put("Seleção transparente", Help("Ao mover ou copiar, deixa transparentes os pontos com a Cor 2.", "Ponha na Cor 2 a cor do fundo antes de mover.", "mover um desenho sem levar o papel branco junto."))
        put("Proporção", Help("Prende o corte a um formato.", example = "9:16 para stories e 1:1 para perfil."))
        put("Linear", Help("A cor muda em linha reta, na direção do arraste.", example = "céu claro embaixo e escuro em cima."))
        put("Radial", Help("A cor muda em círculos a partir do ponto onde você começou.", example = "foco de luz no centro."))
        put("Cor 1 → Cor 2", Help("Passa de uma cor à outra e cobre o que está embaixo."))
        put("Cor 1 → transparente", Help("A cor vai sumindo e deixa ver a imagem.", example = "sombra no rodapé de uma foto para pôr a legenda."))
        put("Fundo na Cor 2", Help("Põe uma faixa da Cor 2 atrás do texto.", example = "legenda legível sobre uma foto cheia de detalhes."))
        put("Fixar", Help("Prende o objeto na imagem, na posição atual.", "Enter faz o mesmo."))
        put("Descartar", Help("Retira o objeto solto sem aplicar."))
        put("Cortar", Help("Corta na área marcada e joga fora o resto.", "Enter faz o mesmo. Ctrl+Z desfaz."))
        put("Cancelar", Help("Sai sem aplicar nada.", "Esc faz o mesmo."))
        put("Aplicar", Help("Confirma a alteração. Ctrl+Z desfaz."))
        put("Restaurar", Help("Volta todos os controles para zero."))
        put("Fonte", Help("O tipo de letra. Mostra todas as fontes instaladas no Windows."))
        put("Tamanho do texto", Help("Altura da letra, em pixels da imagem.", "Em fotos grandes, use valores maiores."))
        put("Negrito", Help("Letra mais grossa.", example = "títulos."))
        put("Itálico", Help("Letra inclinada.", example = "citações."))
        put("Sublinhado", Help("Linha embaixo do texto."))
        put("Tachado", Help("Linha no meio do texto.", example = "preço antigo em uma promoção."))
        put("Alinhar à esquerda", Help("As linhas começam no mesmo ponto."))
        put("Centralizar", Help("As linhas ficam no meio da caixa de texto."))
        put("Alinhar à direita", Help("As linhas terminam no mesmo ponto."))
        put("Tipo de pincel", Help("Cada pincel deixa um traço diferente; a amostra mostra como fica.", "Abra a lista e passe o mouse em cada um."))
        put("Forma a desenhar", Help("Escolhe entre 25 formas, como setas, balões e estrelas.", "Abra a lista, escolha e arraste sobre a imagem."))
        put("Contorno da forma", Help("A linha em volta da forma, na Cor 1: contínua, tracejada, pontilhada ou nenhuma."))
        put("Preenchimento da forma", Help("O que vai dentro da forma: nada, a Cor 2 ou um degradê entre as duas cores."))
        // Proporções do corte
        put("Livre", Help("Você define a largura e a altura à vontade."))
        put("Original", Help("Mantém o formato que a imagem já tem."))
        put("Quadrado 1:1", Help("Largura igual à altura.", example = "foto de perfil."))
        put("Foto 3:2", Help("Formato deitado das câmeras.", example = "revelar em 10 × 15."))
        put("Foto 2:3", Help("Formato em pé das câmeras.", example = "retrato revelado em 10 × 15."))
        put("4:3", Help("Formato deitado das fotos de celular."))
        put("3:4", Help("Formato em pé das fotos de celular."))
        put("Vídeo 16:9", Help("Formato de TV e de vídeo.", example = "capa de vídeo no YouTube."))
        put("Vertical 9:16", Help("Tela de celular em pé.", example = "stories e status."))
        put("Post 4:5", Help("Um pouco mais alto que largo.", example = "publicação que ocupa mais espaço na tela do Instagram."))
        put("Documento A4", Help("Formato da folha A4 em pé.", example = "ajustar a foto de um documento antes de imprimir."))
        // Menus
        put("Menu Arquivo", Help("Abrir, salvar, exportar em PDF ou Word, imprimir e converter várias imagens."))
        put("Menu Editar", Help("Desfazer, copiar, colar e controlar a parte selecionada."))
        put("Menu Imagem", Help("Mudar o tamanho, cortar, girar, tirar o fundo e ler o texto da imagem."))
        put("Menu Camada", Help("Criar e juntar camadas, que funcionam como folhas transparentes empilhadas.", example = "escrever sobre a foto sem riscar a foto."))
        put("Menu Ajustes", Help("Melhorar a luz e as cores, aplicar filtros e efeitos."))
        put("Menu Exibir", Help("Zoom, réguas, painéis e tema. Nada aqui altera a imagem."))
        put("Menu Ajuda", Help("Atalhos, atualização e informações do aplicativo."))
        put("Sobre o Dionisio", Help("Versão, autor, contatos e licenças."))
        put("Sair", Help("Fecha o aplicativo. Se houver algo para salvar, pergunta antes."))
        // Painel lateral
        put("Cor 1", Help("A cor do botão esquerdo do mouse: traços, textos e contornos.", "Clique aqui e escolha a cor abaixo."))
        put("Cor 2", Help("A cor do botão direito. Também preenche as formas e o que for apagado no Fundo.", "Clique aqui e escolha a cor abaixo."))
        put("Escolher a cor", Help("Para a direita, a cor fica mais viva; para baixo, mais escura.", "Clique ou arraste até achar o tom."))
        put("Faixa de cores", Help("Escolhe a cor base: vermelho, amarelo, verde, azul…", "Depois, acerte o tom no quadro acima."))
        put("Código da cor", Help("O código que identifica a cor exata, usado em sites e marcas.", "Digite ou cole o código e tecle Enter.", "24485D é um azul-petróleo."))
        put("Vermelho, verde e azul", Help("A receita da cor: quanto há de vermelho (R), verde (G) e azul (B), de 0 a 255."))
        put("Camadas", Help("Folhas transparentes empilhadas; a de cima cobre a de baixo. Você edita a que está destacada.", "Clique para escolher e clique duas vezes para mudar o nome.", "foto embaixo, texto em cima."))
        put("Modo de mistura", Help("Como a camada se combina com as de baixo.", "Abra a lista e passe o mouse em cada modo.", "Multiplicar para uma sombra."))
        put("Opacidade da camada", Help("O quanto a camada cobre o que está embaixo.", example = "30% para uma marca d'água."))
        put("Gráfico de tons", Help("Mostra quanto há de escuro (à esquerda) e de claro (à direita).", "Tudo à esquerda: foto escura. Tudo à direita: foto estourada."))
        // Abas e barra de baixo
        put("Imagem aberta", Help("Cada imagem fica em uma aba. O ponto azul avisa que há algo para salvar.", "Clique para ver. Ctrl+Tab passa para a próxima e o botão do meio do mouse fecha."))
        put("Fechar", Help("Fecha. Se houver algo para salvar, pergunta antes."))
        put("Medidas da imagem", Help("Largura e altura da imagem, em pixels."))
        put("Profundidade de cor", Help("Quantos tons cada cor pode ter. Para mudar, use o menu Imagem."))
        put("Pontos por polegada", Help("Quantos pixels saem em cada polegada impressa (dpi). 300 é o ideal para papel.", "Para mudar: Arquivo > Propriedades da imagem."))
        put("Área marcada", Help("Largura e altura da seleção, em pixels."))
        put("Posição do mouse", Help("Distância do ponteiro até o canto de cima, à esquerda, em pixels."))
        put("Zoom", Help("O quanto a visão está ampliada. A imagem não muda.", "Arraste o controle ou use Ctrl com a roda do mouse."))
        // Janelas
        put("Criar", Help("Abre a imagem em branco com estas medidas."))
        put("Tamanho da imagem", Help("Largura × altura.", "Escolha ao lado se o número é em pixels, centímetros ou polegadas."))
        put("Resolução", Help("Quantos pixels saem em cada polegada impressa (dpi).", "96 para tela e 300 para papel."))
        put("Fundo", Help("O que aparece onde ainda não há desenho."))
        put("Fundo branco", Help("Como uma folha de papel."))
        put("Fundo na Cor 2 do painel", Help("Usa a Cor 2 escolhida no painel de cores."))
        put("Fundo transparente", Help("Sem fundo. O quadriculado mostra o que está vazio.", example = "logotipos e figurinhas."))
        put("px", Help("Pixels: os pontos da tela."))
        put("cm", Help("Centímetros, calculados pela resolução.", example = "uma foto 3 × 4 cm."))
        put("pol", Help("Polegadas. Uma polegada tem 2,54 cm."))
        put("Qualidade", Help("Quanto maior, mais fiel e mais pesado fica o arquivo.", "Entre 85 e 92, quase não se nota diferença."))
        put("Sem perda", Help("Guarda a imagem exatamente como está, com arquivo maior.", example = "original que você ainda vai editar."))
        put("Manter 16 bits por canal", Help("Guarda todos os tons da imagem.", "Desligue para um arquivo menor e mais compatível."))
        put("Projeto do Dionisio", Help("Guarda tudo: camadas, transparência e 16 bits.", "Só o Dionisio abre. Para enviar a alguém, salve também em JPG ou PNG."))
        put("Gravar o arquivo", Help("Escolhe a pasta e o nome e grava a imagem."))
        put("Medida", Help("Como você quer informar o tamanho novo."))
        put("Pixels", Help("Informa o número exato de pontos.", example = "1920 de largura para a TV."))
        put("Porcentagem", Help("Informa em relação ao tamanho atual.", example = "50% deixa com metade da largura e da altura."))
        put("Manter a proporção", Help("Ao mudar a largura, a altura acompanha.", "Solte só se quiser esticar ou achatar a imagem."))
        put("Atalhos", Help("Tamanhos prontos em relação ao atual. 50% é a metade."))
        put("Método", Help("Como os pixels novos são calculados.", "Abra a lista e passe o mouse para ver quando usar cada um."))
        put("Novo tamanho da tela", Help("Largura × altura da área de desenho. A imagem não estica."))
        put("Posição", Help("De que lado a imagem fica no tamanho novo.", "Clique no meio para sobrar espaço igual em volta."))
        put("Ângulo", Help("Gira a imagem: para a direita, no sentido do relógio.", "Perto do zero o controle encaixa sozinho."))
        put("Ângulo exato", Help("Digite o ângulo, com casas decimais se precisar.", example = "-1,5 para acertar um horizonte torto."))
        put("Inclinação horizontal", Help("Empurra o topo para um lado e a base para o outro.", example = "deixar um desenho com aspecto de itálico."))
        put("Inclinação vertical", Help("Sobe um lado e desce o outro.", example = "simular um cartaz visto de lado."))
        put("Páginas", Help("Quais páginas do PDF abrir. Cada uma vira uma aba.", example = "1-3, 5 abre as páginas 1, 2, 3 e 5."))
        put("Abrir as páginas", Help("Abre cada página escolhida como uma imagem, em uma aba."))
        put("Não salvar", Help("Fecha e perde as alterações feitas desde a última gravação."))
        put("Salvar tudo", Help("Salva uma imagem de cada vez e depois fecha."))
        put("Recuperar", Help("Abre as cópias automáticas para você continuar de onde parou."))
        put("Descartar as cópias", Help("Apaga as cópias automáticas. Não dá para desfazer."))
        put("Pasta", Help("Escolhe onde gravar as imagens convertidas.", "Se não escolher, ficam na pasta da primeira imagem."))
        put("Limpar", Help("Esvazia a lista. Os arquivos continuam no computador."))
        put("Adicionar", Help("Escolhe as imagens a converter.", "Segure Ctrl ou Shift para marcar várias."))
        put("Tirar da lista", Help("Tira só desta lista. O arquivo continua no computador."))
        put("Converter", Help("Cria uma cópia de cada imagem no formato escolhido e abre a pasta."))
        put("Compactar JPG sem recomprimir", Help("Guarda o JPG dentro do JPEG XL sem perder nada, com cerca de 20% a menos.", "Converta de volta para JPG e o arquivo original reaparece, idêntico."))
        put("Recuperar o JPG original", Help("Devolve o JPG idêntico ao que foi compactado.", "Só funciona com JXL criado a partir de um JPG."))
        put("Imagens", Help("Usa só a imagem atual ou todas as abas abertas."))
        put("Só esta", Help("Usa apenas a imagem da aba atual."))
        put("Todas as abas", Help("Junta as imagens abertas, uma por página.", "A ordem é a das abas.", "várias fotos de um contrato em um único PDF."))
        put("Exportar", Help("Escolhe a pasta e o nome e cria o documento."))
        put("Idioma", Help("O idioma do texto que está na imagem.", "Para ter mais idiomas, instale o pacote nas Configurações do Windows."))
        put("Papel", Help("O tamanho da folha."))
        put("Orientação", Help("Folha em pé (retrato) ou deitada (paisagem)."))
        put("Tamanho na página", Help("Como a imagem ocupa a folha.", "Abra a lista e passe o mouse em cada opção."))
        put("Escala", Help("Porcentagem do tamanho real da imagem."))
        put("Folhas", Help("Quantas folhas na largura × quantas na altura do pôster."))
        put("Centralizar na página", Help("Ligado, a imagem fica no meio da folha. Desligado, encosta no canto de cima, à esquerda."))
        put("Margem", Help("Espaço branco em volta da imagem.", "Muitas impressoras não alcançam os últimos 5 mm da folha."))
        put("Reduzir o arquivo", Help("Deixa o documento mais leve, com uma pequena perda na imagem.", example = "caber no limite do e-mail."))
        put("Abrir o arquivo depois de exportar", Help("Mostra o documento pronto no programa que você costuma usar."))
        put("Prévia das páginas", Help("Mostra como as páginas vão ficar com as opções ao lado."))
        put("Impressora", Help("Escolhe por onde imprimir.", "Microsoft Print to PDF grava um arquivo em vez de usar papel."))
        put("Cópias", Help("Quantas vezes imprimir."))
        put("Cor da impressão", Help("Colorida ou só em tons de cinza."))
        put("Colorida", Help("Imprime com todas as cores."))
        put("Tons de cinza", Help("Imprime sem cor e poupa a tinta colorida."))
        put("Salvar em PDF", Help("Grava um PDF com esta mesma página, sem usar papel."))
        put("Salvar em TXT", Help("Grava o texto em um arquivo simples, que abre no Bloco de Notas."))
        put("Criar Word", Help("Abre a exportação já pronta para criar um Word só com o texto."))
        put("Copiar o texto", Help("Copia o texto para colar em outro programa."))
        put("Fechar a janela", Help("Fecha esta janela."))
        put("Procurar atualização ao abrir", Help("Consulta o GitHub quando o aplicativo abre e avisa se há versão nova.", "Suas imagens não são enviadas."))
        put("Programa padrão para imagens", Help("Faz o Windows abrir as imagens no Dionisio com um clique duplo."))
        // Propriedades
        put("Arquivo", Help("Onde a imagem está gravada."))
        put("No disco", Help("Espaço que o arquivo ocupa e o formato dele."))
        put("Dimensões", Help("Largura × altura em pixels e o total em megapixels (MP)."))
        put("Impressa", Help("Tamanho no papel com a resolução atual."))
        put("Cor da imagem", Help("Quantos tons por cor e o padrão de cores usado."))
        put("Quantas camadas", Help("Número de camadas da imagem."))
        put("Memória", Help("Memória usada agora, somando as etapas que podem ser desfeitas."))
        // Tela inicial
        put("Abrir imagem", Help("Escolhe uma imagem do computador para editar.", "Também dá para arrastar o arquivo para a janela."))
        put("Colar como imagem", Help("Abre aqui a imagem que você copiou em outro programa.", example = "tire um print com Win+Shift+S e clique aqui."))
        put("Converter vários", getValue("Converter vários arquivos"))
        put("Outro tamanho", getValue("Novo"))
        put("Arquivo recente", Help("Clique para abrir de novo este arquivo."))
        put("Tela em branco", Help("Tamanho comum para desenhar e fazer montagens."))
        put("Full HD", Help("Tamanho da tela de muitos monitores e TVs.", example = "papel de parede."))
        put("4K", Help("Quatro vezes os pixels do Full HD.", example = "telas 4K e recortes com folga."))
        put("Quadrado", Help("Largura igual à altura.", example = "post do Instagram."))
        put("Vertical", Help("Tela de celular em pé.", example = "stories e status."))
        put("Folha A4", Help("Folha A4 com qualidade de impressão.", example = "cartaz, convite ou aviso."))
        // Sobre
        put("Voltar", Help("Volta para a tela anterior."))
        put("Verificar de novo", Help("Consulta o GitHub outra vez."))
        put("Baixar e instalar", Help("Baixa a versão nova, confere se o arquivo está íntegro e deixa pronta para instalar."))
        put("Ver no GitHub", Help("Abre no navegador a página da versão, com as novidades."))
        put("Instalar agora", Help("Fecha o Dionisio e abre o instalador. Antes, pergunta sobre o que não foi salvo."))
        put("Tentar de novo", Help("Repete a operação que falhou."))
        put("Site e portfólio", Help("Abre no navegador o site de quem criou o aplicativo."))
        put("Repositório do Dionisio", Help("Abre no navegador o código do aplicativo e as versões."))
        put("GitHub", Help("Abre no navegador os outros projetos do autor."))
        put("LinkedIn", Help("Abre no navegador o perfil profissional do autor."))
        put("Licença", Help("Abre no navegador a página deste projeto, usado dentro do Dionisio."))
    }
}

/**
 * As explicações foram escritas para mouse e teclado. No celular, cada frase passa por aqui:
 * frases que só valem com teclado ou mouse saem, e os verbos de clique viram toque.
 */
object TouchText {
    /** Frases inteiras reescritas à mão, quando trocar palavras não basta. */
    private val whole = mapOf(
        "A Cor 1 sai no botão esquerdo do mouse e a Cor 2, no direito." to "A Cor 1 sai no traço do dedo. A Cor 2 entra no fundo, no preenchimento das formas e no que a borracha apaga.",
        "A cor do botão esquerdo do mouse: traços, textos e contornos." to "A cor do traço do dedo: traços, textos e contornos.",
        "A cor do botão direito." to "A segunda cor.",
        "Contorne com o botão pressionado; ao soltar, o contorno se fecha sozinho." to "Contorne com o dedo; ao soltar, o contorno se fecha sozinho.",
        "Nem precisa trocar de ferramenta: segure Espaço, ou o botão do meio do mouse, e arraste." to "Nem precisa trocar de ferramenta: arraste com dois dedos.",
        "Clique para aproximar e use o botão direito para afastar." to "Toque para aproximar. Para afastar, junte dois dedos na imagem.",
        "Distância do ponteiro até o canto de cima, à esquerda, em pixels." to "Distância do dedo até o canto de cima, à esquerda, em pixels.",
        "Também dá para arrastar o arquivo para a janela." to "Também dá para compartilhar uma foto da galeria com o Dionisio.",
        "Arraste o controle ou use Ctrl com a roda do mouse." to "Arraste o controle ou afaste e junte dois dedos na imagem.",
        "Segure Ctrl ou Shift para marcar várias." to "Toque em Marcar várias, no alto da galeria.",
        "Se não escolher, ficam na pasta da primeira imagem." to "Se não escolher, ficam em Downloads, na pasta Dionisio.",
        "Cria uma cópia de cada imagem no formato escolhido e abre a pasta." to "Cria uma cópia de cada imagem no formato escolhido e mostra onde ficaram.",
    )

    private val keyboard = Regex("""\b(Ctrl|Shift|Alt|Enter|Esc|Tab|Win|F\d+)\b|(?<=\S )Espaço\b|\btecla|botão direito|botão do meio|roda do mouse|com o direito|\[ e \]""")

    private val words = listOf(
        "Dê dois cliques" to "Toque duas vezes", "dê dois cliques" to "toque duas vezes", "dois cliques" to "dois toques",
        "clique duplo" to "toque duplo", "Clique duas vezes" to "Toque duas vezes", "clique duas vezes" to "toque duas vezes",
        "Clique" to "Toque", "clique" to "toque", "cliques" to "toques", "clicado" to "tocado", "clicar" to "tocar",
        "passe o mouse em cada um" to "toque e segure cada um", "passe o mouse em cada modo" to "toque e segure cada modo",
        "passe o mouse em cada opção" to "toque e segure cada opção", "passe o mouse para ver" to "toque e segure para ver",
        "ao passar o mouse" to "ao tocar e segurar", "o ponteiro do mouse" to "o dedo", "o ponteiro" to "o dedo", "do mouse" to "",
        "instaladas no Windows" to "do Android", "instalada no Windows" to "do Android", "do Windows" to "do Android", "no Windows" to "no Android",
        "o Windows" to "o Android", "Windows" to "Android", "do computador" to "do aparelho", "no computador" to "no aparelho",
        "seu computador" to "seu celular", "o computador" to "o aparelho", "com o botão pressionado" to "com o dedo", "a janela" to "a tela",
    )

    fun adapt(text: String): String {
        if (text.isEmpty()) return text
        val sentences = Regex("""(?<=[.!?])\s+""").split(text.trim())
        return sentences.mapNotNull { s ->
            whole[s] ?: if (keyboard.containsMatchIn(s)) null else words.fold(s) { acc, (a, b) -> acc.replace(a, b) }.replace("  ", " ")
        }.joinToString(" ")
    }

    fun adapt(h: Help) = Help(adapt(h.what), adapt(h.how), adapt(h.example))
}
