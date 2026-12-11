# MBG Som LED

App Android para controlar o controlador **Gledopto GL-C-016WL-D (WLED)** no som do carro.

## O que faz
- **Efeitos**: 50 efeitos separados por categoria (Básicos, Cores, Movimento, Natureza, Sinalização e Música ♪), com busca.
- **Zonas**: divide a fita em trechos (porta-malas, painel, assoalho…), cada um com nome, tamanho, efeito, cores, paleta, velocidade, intensidade, brilho, inverter e espelhar.
- **Cenas**: salva tudo como estiver aceso e aplica com um toque (fica salvo no controlador).
- **Som**: liga o microfone da placa e ajusta sensibilidade, corte de ruído e ajuste automático. Efeitos de música aparecem com ♪.
- **Config**: endereço do controlador e painel completo do WLED dentro do app.

## No carro
1. Celular na rede **WLED-AP** (senha padrão `wled1234`). Se o Android avisar "sem internet", mande manter conectado.
2. Abra o app. O endereço padrão já é `4.3.2.1`.

## Como gerar o APK
A cada envio pro GitHub, o Actions compila e publica o APK em **Releases → latest**:

`https://github.com/<seu-usuario>/<repo>/releases/latest/download/MBG-Som-LED.apk`

O APK é sempre assinado com a mesma chave (`app/mbg.jks`), então cada versão nova instala por cima da anterior.

---

# MBG Wallpapers (pasta `wallpapers/`)

Galeria de wallpapers **4K** (fotos e artes reais, do wallhaven.cc, só conteúdo para todos os públicos) com **efeito parallax**: a imagem se mexe quando você inclina o celular (giroscópio). Feito para o Galaxy S22 Ultra.

**Baixar:** https://github.com/nosmika-sys/MBG-Som/releases/latest/download/MBG-Wallpapers.apk

- Filtros: Em alta, Mais curtidos, Recentes, Aleatório, busca por palavra (em inglês), categorias Geral/Anime/Pessoas.
- "Somente 4K" mostra só imagens em pé com pelo menos 2160×3840.
- A prévia abre a imagem em resolução original com o efeito funcionando antes de aplicar.
- Opção de colocar a mesma imagem (parada) na tela de bloqueio.
- Ajustes de intensidade e velocidade de volta ao centro.
- O app verifica sozinho se há versão nova e baixa/instala o APK em "Ajustes".
