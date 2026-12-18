<p align="center">
  <img src="art/dionisio.png" width="128" alt="Ícone do Dionisio: um prisma de gelo dividindo a luz">
</p>

<h1 align="center">Dionisio</h1>

<p align="center">
  Editor de imagens para Windows e Android: a simplicidade do Paint, com camadas, 16 bits por canal,<br>
  JPEG XL, AVIF e HEIC, IA que remove o fundo sem internet e saída para PDF, Word e impressora.<br>
  Grátis, de código aberto, sem conta e sem anúncios.
</p>

<p align="center">
  <a href="https://github.com/Ald3b4r4n/Dionisio/releases/latest"><b>Baixar a última versão</b></a>
</p>

<p align="center">
  <img src="docs/screenshots/editor.png" width="820" alt="Editor com uma foto, uma elipse tracejada, uma seta e um texto sobre ela">
</p>

## Baixar

Na [página de releases](https://github.com/Ald3b4r4n/Dionisio/releases/latest):

| Arquivo | Para quem |
|---|---|
| `Dionisio-x.y.z-windows-setup.exe` | Windows 10 e 11 de 64 bits. Instalador comum: não pede administrador e se atualiza pelo próprio app. |
| `Dionisio-x.y.z-windows.msi` | Windows, instalação por linha de comando ou em rede. |
| `Dionisio-x.y.z-windows-portable.zip` | Windows, sem instalar: extraia e abra `Dionisio.exe`. |
| `Dionisio-x.y.z-android.apk` | Celulares e tablets com Android 10 ou mais novo (processador ARM de 64 bits, o de quase todos os aparelhos desde 2019). |

**No Android:** abra o link da release no celular, baixe o `.apk` e toque nele. Na primeira vez o Android pede para permitir instalar apps do navegador ou do gerenciador de arquivos; depois disso, as atualizações aparecem no próprio Dionisio. O app não está na Play Store.

**No Windows:** não é preciso ter Java. Os arquivos não têm assinatura digital paga, então o Windows pode mostrar o aviso do SmartScreen na primeira vez ("Mais informações" e depois "Executar assim mesmo"). A remoção de fundo com IA usa o Visual C++ da Microsoft, presente na maioria dos computadores; se faltar, o app avisa e mostra onde baixar. Os hashes ficam em `SHA256SUMS.txt`.

## O que ele faz

**Tudo do Paint:** lápis, 10 pincéis, borracha, balde, conta-gotas, texto, 25 formas (com curva e polígono), seleção retangular e livre, recorte, redimensionar, girar, inclinar, espelhar, lupa, réguas, grade de pixels, colar, imprimir, papel de parede e scanner.

**Explica-se sozinho:** passe o mouse sobre qualquer ferramenta, menu ou opção e um cartão diz o que ela faz, como usar e quando serve, com um exemplo. Quem já conhece pode desligar em **Ajuda > Explicações ao passar o mouse**.

<p align="center">
  <img src="docs/screenshots/ajuda-ferramenta.png" width="410" alt="Cartão que explica a ferramenta Cortar ao passar o mouse">
  <img src="docs/screenshots/ajuda-menu.png" width="410" alt="Cartão que explica o item Exportar documento do menu Arquivo">
</p>

**Arruma a foto e volta atrás quando quiser:**

- **Remover fundo com IA:** reconhece a pessoa ou o objeto principal e apaga o resto. Roda no seu computador, sem internet.
- **Apagar objeto:** pinte sobre um poste, um fio ou uma pessoa ao fundo e o lugar é refeito com o que há em volta.
- **Pincel de desfazer:** pinte uma região e só ela volta a ser como era. Serve também para devolver cor a uma parte da foto em preto e branco.
- **Ajustes à parte:** cor, luz e filtros ficam numa camada por cima. A foto não muda, e dá para reabrir o ajuste e trocar os valores.
- **Texto sempre editável:** clique num texto já colocado e mude palavra, fonte ou cor.
- **Endireitar documento:** os quatro cantos da folha são achados sozinhos, e a foto torta vira uma página reta na proporção certa.

<p align="center">
  <img src="docs/screenshots/recorte.png" width="410" alt="Barco recortado da foto pela IA, com o fundo transparente">
  <img src="docs/screenshots/apagar.png" width="410" alt="A mesma foto sem o barco, apagado com o pincel">
  <img src="docs/screenshots/endireitar-1.png" width="410" alt="Folha fotografada de lado com os quatro cantos marcados">
  <img src="docs/screenshots/endireitar-2.png" width="410" alt="A mesma folha reta, de frente">
</p>

**Mostra e explica:**

- **Captura de tela** (F8) de uma parte, de uma janela, do monitor ou de uma **página que rola**, juntada numa imagem só.
- **Números em sequência** (1, 2, 3…) e setas, para montar um passo a passo.

<p align="center">
  <img src="docs/screenshots/captura.png" width="410" alt="Janela Capturar a tela">
  <img src="docs/screenshots/numeros.png" width="410" alt="Foto marcada com os números 1, 2 e 3 e um ajuste de cor à parte">
</p>

**E o que faltava no Paint:**

- **Camadas** com opacidade e 15 modos de mesclagem.
- **Histórico visível:** clique em qualquer etapa para voltar a ela.
- **Cor e luz** com histograma e prévia ao vivo: exposição, brilho, contraste, saturação, temperatura, tonalidade e matiz.
- **58 filtros em 8 categorias** (básicos, retrato, filme antigo, cinema, preto e branco, paisagem, comida e criativos) e **14 efeitos** (desfoque, nitidez, brilho difuso, miniatura, quadrinhos, pontos de jornal…), todos com miniatura da sua própria foto e intensidade regulável. O botão **Tirar filtro** fica sempre à vista, e abrir os filtros de novo muda o que já está aplicado.
- **Varinha mágica, degradê, clonagem, desfoque e pixelização** com o pincel, para corrigir detalhes ou esconder dados.
- **16 bits por canal:** degradês sem faixas, do arquivo aberto ao arquivo salvo.
- **Objetos ajustáveis:** formas e colagens continuam soltas, com alças de tamanho e rotação, até você confirmar.
- **Abas, projeto com camadas (`.dionisio`), salvamento automático** e recuperação depois de uma queda.
- **OCR:** copie o texto de uma imagem ou exporte como documento editável. Usa o reconhecimento do próprio Windows, sem internet.
- **Converter vários arquivos** de uma vez.
- Temas **marfim** e **noite polar**.

<p align="center">
  <img src="docs/screenshots/filtros.png" width="410" alt="Painel de filtros na categoria Cinema, com miniaturas da própria foto">
  <img src="docs/screenshots/corte.png" width="410" alt="Corte com a regra dos terços">
</p>

## No Android

O mesmo editor, com as mesmas ferramentas, adaptado ao toque. Um dedo desenha; dois dedos movem e aproximam a imagem. Tocar e segurar qualquer botão, menu ou opção mostra a explicação dele, escrita para quem usa o dedo, não o mouse.

<p align="center">
  <img src="docs/screenshots/android-inicio.png" width="200" alt="Tela inicial no celular, com os arquivos recentes e de onde vieram">
  <img src="docs/screenshots/android-ferramentas.png" width="200" alt="Todas as ferramentas do celular juntas, com o nome de cada uma">
  <img src="docs/screenshots/android-menu.png" width="200" alt="Menu do celular, com procura no alto e Preferências e Sobre sempre à vista">
  <img src="docs/screenshots/android-galeria.png" width="200" alt="Galeria do celular dentro do Dionisio, com álbuns e fotos por mês">
  <img src="docs/screenshots/android-filtros.png" width="200" alt="Filtros no celular, na categoria Cinema, com o estilo Azul e laranja">
  <img src="docs/screenshots/android-selecao.png" width="200" alt="Seleção livre em volta do barco, no celular">
  <img src="docs/screenshots/android-explicacao.png" width="200" alt="Explicação da varinha mágica ao tocar e segurar">
  <img src="docs/screenshots/android-recorte.png" width="200" alt="Fundo removido pela IA no celular: só o barco ficou">
  <img src="docs/screenshots/android-salvar.png" width="200" alt="Salvar como no celular, com JPEG XL, AVIF, HEIC e WebP">
</p>

- **Tudo com nome e à vista:** embaixo ficam as ferramentas e os botões **Ferramentas**, **Filtros**, **Cor e luz**, **Imagem** e **Camadas**. No **Menu**, escreva o que quer fazer e ele acha a função. O **Sobre** está na tela inicial e no pé do menu.
- **Sempre dá para voltar atrás:** com uma área marcada, o botão **Tirar seleção** aparece sobre a foto. Com um filtro aplicado, aparece **Tirar filtro**.
- **Fotografar documento** abre a câmera, e a foto entra pronta para endireitar e exportar em PDF ou Word.
- **Compartilhar** manda a imagem para qualquer app; e qualquer app pode mandar fotos para o Dionisio.
- **Galeria completa:** todas as fotos do aparelho, por álbum e por mês, com escolha de várias de uma vez. Na pergunta do Android, escolha **Permitir tudo**. Para arquivos do Google Drive ou de outra pasta, toque em **Procurar em arquivos**.
- **Salvar** atualiza a foto original; quando ela foi tirada por outro app, como a câmera, o Android pede a sua confirmação. Com camadas ou ajustes à parte, o app pergunta antes em que formato guardar. **Salvar cópia na galeria** guarda a edição no álbum Dionisio e deixa a original como estava.
- **Converter vários** grava em Downloads › Dionisio, ou na pasta que você escolher.
- Remover fundo com IA e o reconhecimento de texto rodam no aparelho, sem internet. O reconhecimento lê o alfabeto latino (português, inglês, espanhol e outras línguas).
- Fica de fora no celular o que depende do Windows: captura de tela, scanner, atalhos de teclado, JPEG 2000, OpenEXR, SVG e RAW de câmera.

## Formatos de imagem

<p align="center">
  <img src="docs/screenshots/salvar.png" width="720" alt="Salvar como, com JPEG XL escolhido, qualidade e tamanho final">
</p>

**Limitar o tamanho do arquivo:** diga "até 200 KB" e o Dionisio acha a melhor qualidade que cabe. Se nem assim couber, diminui as medidas do arquivo salvo e avisa.

<p align="center">
  <img src="docs/screenshots/limite.png" width="720" alt="Salvar como JPEG com limite de 200 KB: o arquivo ficou com 190 KB">
</p>

| Formato | Abrir | Salvar | Transparência | Sem perda | Profundidade ao salvar |
|---|:---:|:---:|:---:|:---:|:---:|
| **JPEG XL** (`.jxl`) | sim | sim | sim | opcional | até 16 bits |
| **AVIF** (`.avif`) | sim | sim | sim | não | até 12 bits |
| **HEIC** (`.heic`) | sim | sim ¹ | não | não | 8 bits |
| **WebP** | sim | sim | sim | opcional | 8 bits |
| PNG, TIFF, PSD ² | sim | sim | sim | sim | até 16 bits |
| JPEG 2000, OpenEXR | sim | sim | sim | JP2 opcional, EXR sim | até 16 bits |
| JPEG | sim | sim | não | não | 8 bits |
| BMP, GIF, ICO, TGA, QOI | sim | sim | menos BMP | menos GIF | 8 bits |
| SVG, RAW de câmera (DNG, CR2, CR3, NEF, ARW…), DDS, HDR, XCF e outros | sim | não | | | |
| PDF (páginas como imagem) | sim | sim | | | |

¹ No Windows usa o codificador do sistema: requer as extensões HEIF e HEVC da Microsoft Store. No Android o codificador vem no app.<br>
² O PSD abre a composição pronta e salva achatado. Para guardar camadas, use o projeto `.dionisio`.

**JPG em JPEG XL sem recomprimir:** em "Converter vários arquivos", um JPG vira JXL cerca de 20% menor e pode voltar ao JPG original, bit a bit.

Fotos com perfil de cor diferente (Adobe RGB, Display P3, CMYK) são convertidas para sRGB ao abrir.

## Documentos e impressão

| Saída | Só a imagem | Imagem + texto (OCR) | Só o texto (OCR) |
|---|:---:|:---:|:---:|
| **PDF** | sim | sim, pesquisável | sim |
| **Word** (`.docx`) | sim | sim | sim |
| **LibreOffice / Google Docs** (`.odt`) | sim | sim | sim |
| **PowerPoint** (`.pptx`) | sim | | |
| **RTF** e **HTML** | sim | sim | sim |
| **TXT** | | | sim |

Vários arquivos abertos podem virar um documento só, uma imagem por página. Tamanho do papel, orientação, margens e escala aparecem na prévia, tanto para exportar quanto para imprimir. Há também o modo pôster, que divide a imagem em várias folhas.

<p align="center">
  <img src="docs/screenshots/exportar.png" width="410" alt="Exportar para PDF, Word e outros, com prévia da página">
  <img src="docs/screenshots/imprimir.png" width="410" alt="Imprimir com prévia">
</p>

## Mais telas

<p align="center">
  <img src="docs/screenshots/inicio.png" width="410" alt="Tela inicial">
  <img src="docs/screenshots/editor-escuro.png" width="410" alt="Editor no tema noite polar">
  <img src="docs/screenshots/lote.png" width="410" alt="Conversão de vários arquivos">
  <img src="docs/screenshots/sobre.png" width="410" alt="Tela Sobre">
</p>

A lista completa de atalhos do teclado fica em **Ajuda > Atalhos do teclado**.

## Privacidade

As imagens nunca saem do computador ou do celular, nem para a IA que remove o fundo nem para o reconhecimento de texto. No Android, a permissão de fotos serve só para mostrar a galeria dentro do app; sem ela, dá para abrir imagens por **Procurar em arquivos**. A única conexão é a consulta à última versão no GitHub, que pode ser desligada nas **Preferências**. No Android, o envio de estatísticas de uso que vem embutido nas bibliotecas do ONNX Runtime e do ML Kit foi retirado do app.

## Compilar

Requisitos: Windows, JDK 17 (com `JAVA_HOME`) e PowerShell 7. Para o Android, também o SDK do Android (com `ANDROID_HOME`) e a assinatura em `keystore.properties`, que fica fora do Git.

```powershell
.\scripts\get-codecs.ps1                 # baixa ImageMagick, libjxl e a IA de recorte e confere o SHA-256
.\gradlew.bat :desktop:run               # executa no Windows
.\gradlew.bat :desktop:test              # testes, inclusive de uso da interface
.\gradlew.bat :android:assembleDebug     # APK de teste (-Pdionisio.abis=x86_64 para o emulador)
.\scripts\build.ps1                      # testa e gera os pacotes do Windows e do Android em dist\
.\scripts\release.ps1                    # publica a release e apaga a anterior
```

`build.ps1` recria `dist\` a cada execução e remove os resíduos: só a build atual fica no disco. A cópia de trabalho, os temporários e o cache do Gradle ficam no mesmo disco do projeto e são apagados no fim.

O código do editor (`shared`) é o mesmo nos dois sistemas. Cada um tem o seu módulo para o que é próprio dele: `desktop` (Windows) e `android`.

| Pasta | Conteúdo |
|---|---|
| `engine` | Documento em blocos imutáveis, pincéis, formas, filtros, geometria e reconstrução de fundo (Skia) |
| `capture` | Captura de tela e junção de páginas que rolam |
| `codec` | Leitura e gravação das imagens, projeto `.dionisio` e ponte com o Windows e recorte com IA |
| `docs` | PDF, Word, ODT, PowerPoint, RTF, HTML e impressão |
| `ui` | Interface em Compose Multiplatform; no Android, a tela de celular fica em `Phone.kt`, `PhoneBars.kt` e `PhoneMenu.kt`, em `android/.../ui` |
| `support` | Preferências, atualização e pastas |

As capturas desta página são da interface real, geradas por `.\gradlew.bat :desktop:screenshots`. A foto da lagoa foi criada por IA para servir de exemplo.

## Licenças

O Dionisio usa a [licença MIT](LICENSE). Ele acompanha e utiliza:
[ImageMagick](https://imagemagick.org/license/) (com libheif e libde265, LGPL 3, e outras bibliotecas listadas no `NOTICE.txt` do pacote),
[libjxl](https://github.com/libjxl/libjxl) (BSD),
[ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT),
[IS-Net](https://github.com/xuebinqin/DIS) (modelo de recorte, Apache 2.0, na versão do projeto [rembg](https://github.com/danielgatis/rembg), com os pesos em 16 bits),
[Skia](https://skia.org) e [Skiko](https://github.com/JetBrains/skiko),
[Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) e Kotlin (Apache 2.0),
[PDFBox](https://pdfbox.apache.org) (Apache 2.0) e
[JNA](https://github.com/java-native-access/jna) (Apache 2.0).
No Android, também [jxl-coder](https://github.com/awxkee/jxl-coder) e [avif-coder](https://github.com/awxkee/avif-coder) (Apache 2.0, com libjxl, libavif, libheif e dav1d) e o reconhecimento de texto do [ML Kit](https://developers.google.com/ml-kit/terms) (termos do Google).

---

Feito por [Antônio Rafael](https://antoniorafael.com.br), A&R Software Development.
