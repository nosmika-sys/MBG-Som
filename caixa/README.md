# MBG Som Caixa

Caixinha de som portátil com mascote na tela.

- **DevKit (ESP32 WROOM-32)**: recebe a música pelo Bluetooth ("MBG Som"), processa (EQ 10 bandas, crossover sub/médio em 100 Hz, limitadores) e toca no PCM5102. Analisa o "clima" da música (batida, energia, grave).
- **Tela (ESP32-S3 JC3248W535)**: olhos de robô + faixa da música. Fala com o DevKit pelo cabo (UART) e com o app pelo BLE.
- **App Android**: Player, Equalizador e Mascote. Descobre o gênero da música pela internet do celular (busca do iTunes) e manda pra caixa.

## Baixar o app
`https://github.com/nosmika-sys/MBG-Som/releases/download/caixa-latest/MBG-Som-Caixa.apk`

## Firmware
`firmware/mbg_s3/mbg_s3.ino` e `firmware/mbg_devkit/mbg_devkit.ino` (Arduino IDE).
