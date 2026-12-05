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
