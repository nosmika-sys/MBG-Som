// =============================================================
//  MBG Som - Caixinha com mascote  |  ETAPA 5b: olhos + faixa + clima + BLE + acessorios por genero
//  Placa: ESP32-S3 JC3248W535 (tela 3,5" AXS15231B, QSPI)
//
//  Biblioteca: "GFX Library for Arduino" (moononournation)
//  Placa na IDE: ESP32S3 Dev Module | Flash QIO 80MHz | 16MB
//                PSRAM: OPI PSRAM   | USB CDC On Boot: Enabled
//
//  Tela deitada 480x320:
//    - olhos de robo (reagem ao toque, a musica, ao volume, dormem sozinhos)
//    - faixa de baixo: nome da musica / artista + botoes  |<<   >||   >>|
//
//  Teste pelo Monitor Serial (115200, Nova linha):
//    normal | feliz | bravo | triste | surpreso | dormir | piscar | cor R G B
//    acess bone | acess cowboy | acess auto | genero Sertanejo ...
//    Qualquer outro texto vai pro DevKit: VOL 40 | PLAY | PAUSE | NEXT | PREV | GET ...
// =============================================================
#include <Arduino_GFX_Library.h>
#include <Wire.h>
#include <Preferences.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLE2902.h>
#include <mutex>

// ---------- Pinos da placa ----------
#define PIN_BL        1
#define TOUCH_SDA     4
#define TOUCH_SCL     8
#define TOUCH_ADDR    0x3B

// ---------- Cabo com o DevKit (conector P3) ----------
#define LINK_TX   17   // IO17 -> RX2 do DevKit
#define LINK_RX   18   // IO18 <- TX2 do DevKit
#define LINK_BAUD 115200
HardwareSerial Link(1);

// ---------- Ajustes do comportamento (mudamos depois) ----------
// (o app muda e fica salvo)
unsigned long DORMIR_APOS_MS = 60000;         // sem musica -> dorme (0 = nunca)
float REACAO_MUSICA = 0.14f;                  // quanto os olhos "pulam" com o grave
int brilho = 100;                             // luz da tela 0..100
String nomeMascote = "MBG Som";
uint8_t corR = 0, corG = 220, corB = 255;
Preferences cfg;

// ---------- BLE (app no celular) ----------
// Mesmo protocolo de texto do cabo: o app manda linhas, o S3 responde linhas.
#define BLE_SERVICO "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
#define BLE_RX      "6e400002-b5a3-f393-e0a9-e50e24dcca9e"   // app -> S3 (write)
#define BLE_TX      "6e400003-b5a3-f393-e0a9-e50e24dcca9e"   // S3 -> app (notify)
BLECharacteristic *bleTx = nullptr;
volatile bool appConectado = false;
bool appEraConectado = false;
std::mutex muxApp;                            // protege a fila (String usa memoria: nada de portMUX)
String filaApp;                               // linhas que chegaram do app (processadas no loop)

// genero vindo do app (o app descobre pela internet do celular)
String genero;
int climaGenero = -1;                         // -1 = sem genero -> usa o clima pelo som

// ---------- Acessorios (pelo genero da musica, ou fixo pelo app) ----------
enum Acessorio { A_NENHUM, A_BONE, A_COWBOY, A_GAUCHO, A_COURO, A_PANAMA, A_BOINA, A_RASTA,
                 A_FONES, A_OCULOS, A_AUREOLA, A_CHIFRES, A_CORACOES, A_ESTRELAS, A_TIROLES, A_TOTAL };
const char *NOME_ACESS[] = {"nenhum", "bone", "cowboy", "gaucho", "couro", "panama", "boina", "rasta",
                            "fones", "oculos", "aureola", "chifres", "coracoes", "estrelas", "tiroles"};
int acessFixo = -1;            // -1 = automatico (pelo genero); senao o acessorio escolhido no app
int acessGenero = A_NENHUM;    // o que o genero atual pede
int acessAtual() { return acessFixo >= 0 ? acessFixo : acessGenero; }
bool temChapeu(int a) { return a == A_BONE || a == A_COWBOY || a == A_GAUCHO || a == A_COURO || a == A_PANAMA || a == A_BOINA || a == A_RASTA || a == A_AUREOLA || a == A_CHIFRES || a == A_TIROLES; }

// ---------- Estado vindo do DevKit ----------
bool linkOk = false, btConectado = false, tocando = false;
int  volume = -1;
String titulo, artista;
unsigned long ultimoRx = 0, ultimoPing = 0;
float nivelSub = 0, nivelPrin = 0;            // 0..1, vindos do DevKit (LVL)
// clima da musica (DevKit analisa o som): 0 normal, 1 animada, 2 pesada, 3 calma
int clima = 0, bpm = 0;
const char *NOME_CLIMA[] = {"normal", "animada", "pesada", "calma"};
float batida = 0;          // impulso de cada batida (decai rapido)
int ladoBatida = 1;        // na musica animada o olhar alterna de lado a cada batida

// ---------- Tela ----------
Arduino_DataBus *bus = new Arduino_ESP32QSPI(45, 47, 21, 48, 40, 39);
Arduino_GFX     *lcd = new Arduino_AXS15231B(bus, GFX_NOT_DEFINED, 0, false, 320, 480);
Arduino_Canvas  *tela = new Arduino_Canvas(320, 480, lcd, 0, 0, 0);
const int W = 480, H = 320;

// faixa de baixo
const int FAIXA_Y = 252, FAIXA_H = H - FAIXA_Y;
const int BTN_W = 56, BTN_X0 = W - 3 * BTN_W - 8;    // 3 botoes na direita
const int TXT_X = 14, TXT_W = BTN_X0 - TXT_X - 10;
uint16_t corOlho, corOlhoAgora, corTexto, corTexto2, corBotao, corFaixa;

// ---------- Mascote ----------
const int OLHO_L = 110, OLHO_A = 130, OLHO_RAIO = 28, OLHO_DIST = 150;
bool faixaVisivel = false;
enum Expressao { NORMAL, FELIZ, BRAVO, TRISTE, SURPRESO, DORMINDO };
Expressao expr = NORMAL;
unsigned long exprAte = 0;
float olharX = 0, olharY = 0, alvoX = 0, alvoY = 0;
float escala = 1, alvoEscala = 1, abertura = 1;
float feliz = 0, bravo = 0, triste = 0;
float centroY = H / 2, pulo = 0, tamAcess = 1.0f;
unsigned long proxPiscada = 0, proxOlhada = 0, ultimaAtividade = 0;
int fasePiscada = 0;
const float velPiscada = 0.35f;

// faixa: rolagem do texto, botao apertado, aviso de volume
float rolagem = 0;
int botaoAceso = -1;  unsigned long botaoAte = 0;
unsigned long volumeAte = 0;

float suave(float a, float b, float k) { return a + (b - a) * k; }

// ---------- Texto: a fonte da tela nao tem acento, entao troco por letra simples ----------
String semAcento(const String &in) {
  String out;
  for (size_t i = 0; i < in.length(); i++) {
    uint8_t c = in[i];
    if (c < 0x80) { out += (char)c; continue; }
    if (c == 0xC3 && i + 1 < in.length()) {
      uint8_t d = in[++i];
      const char *mapa = "AAAAAAACEEEEIIIIDNOOOOOxOUUUUYPsaaaaaaaceeeeiiiidnooooo/ouuuuypy";
      if (d >= 0x80 && d <= 0xBF) out += mapa[d - 0x80];
      continue;
    }
    // outros simbolos: pula os bytes de continuacao
    while (i + 1 < in.length() && ((uint8_t)in[i + 1] & 0xC0) == 0x80) i++;
    out += ' ';
  }
  return out;
}

// ---------- Touch ----------
bool lerToque(int &x, int &y) {
  const uint8_t cmd[11] = {0xB5, 0xAB, 0xA5, 0x5A, 0, 0, 0, 8, 0, 0, 0};
  uint8_t d[8] = {0};
  Wire.beginTransmission(TOUCH_ADDR);
  Wire.write(cmd, sizeof(cmd));
  if (Wire.endTransmission() != 0) return false;
  if (Wire.requestFrom(TOUCH_ADDR, 8) != 8) return false;
  for (int i = 0; i < 8; i++) d[i] = Wire.read();
  if (d[1] == 0 || d[1] > 2) return false;
  int rx = ((d[2] & 0x0F) << 8) | d[3];
  int ry = ((d[4] & 0x0F) << 8) | d[5];
  if (rx > 320 || ry > 480) return false;
  x = ry;  y = 319 - rx;
  return true;
}

// ---------- Mascote ----------
void mudarExpressao(Expressao e, unsigned long durMs = 0) {
  expr = e;
  exprAte = durMs ? millis() + durMs : 0;
}
void acordar() {
  ultimaAtividade = millis();
  if (expr == DORMINDO) mudarExpressao(SURPRESO, 1000);
}

void desenharOlho(int lado) {
  float esc = escala * tamAcess;
  float w = OLHO_L * esc;
  float h = OLHO_A * esc * max(abertura, 0.06f);
  float cx = W / 2 + lado * OLHO_DIST * tamAcess / 2 + olharX;
  float cy = centroY + olharY - pulo;
  int x = cx - w / 2, y = cy - h / 2;
  int r = min((int)(OLHO_RAIO * esc), (int)(h / 2));
  tela->fillRoundRect(x, y, w, h, r, corOlhoAgora);

  if (feliz > 0.02) {
    float hh = OLHO_A * esc;
    tela->fillEllipse(cx, cy + h / 2 + hh * 0.35 - feliz * hh * 0.35, w * 0.75, hh * 0.6 * feliz + 1, RGB565_BLACK);
  }
  if (bravo > 0.02) {
    float q = h * 0.55 * bravo;
    int xi = (lado < 0) ? x + w : x, xe = (lado < 0) ? x : x + w;
    tela->fillTriangle(xe, y - 2, xi, y - 2, xi, y + q, RGB565_BLACK);
  }
  if (triste > 0.02) {
    float q = h * 0.5 * triste;
    int xi = (lado < 0) ? x + w : x, xe = (lado < 0) ? x : x + w;
    tela->fillTriangle(xi, y - 2, xe, y - 2, xe, y + q, RGB565_BLACK);
  }
}

void atualizarAnimacao() {
  unsigned long agora = millis();
  if (exprAte && agora > exprAte) { expr = NORMAL; exprAte = 0; }

  // dorme sozinho sem musica; acorda quando a musica volta
  if (tocando) ultimaAtividade = agora;
  if (DORMIR_APOS_MS && expr != DORMINDO && agora - ultimaAtividade > DORMIR_APOS_MS) mudarExpressao(DORMINDO);

  float aF = 0, aB = 0, aT = 0, aAbre = 1;
  alvoEscala = 1;
  switch (expr) {
    case FELIZ:    aF = 1; break;
    case BRAVO:    aB = 1; alvoEscala = 0.95; break;
    case TRISTE:   aT = 1; alvoEscala = 0.95; break;
    case SURPRESO: alvoEscala = 1.2; break;
    case DORMINDO: aAbre = 0.06; break;
    default: break;
  }

  // reacao a musica: o grave do sub faz os olhos pulsarem e "pularem"
  bool musica = tocando && expr != DORMINDO;
  float lvl = musica ? nivelSub : 0;
  int c = musica ? (climaGenero >= 0 ? climaGenero : clima) : 0;
  batida *= 0.80f;                                     // impulso some em ~150 ms
  alvoEscala *= 1.0f + lvl * REACAO_MUSICA;
  float alvoPulo = lvl * 14.0f;
  float tremor = 0;

  if (c == 1) {                                        // ANIMADA: pula na batida, olhar de festa
    alvoPulo += batida * 22.0f;
    alvoEscala *= 1.0f + batida * 0.08f;
    if (expr == NORMAL) aF = max(aF, 0.35f);
  } else if (c == 2) {                                 // PESADA: cara de concentrado, treme no grave
    if (expr == NORMAL) aB = max(aB, 0.45f);
    alvoEscala *= 1.0f + batida * 0.12f;
    tremor = lvl * 6.0f + batida * 6.0f;
  } else if (c == 3) {                                 // CALMA: olhos meio fechados, balancando devagar
    if (expr == NORMAL) { aAbre = 0.6f; aF = max(aF, 0.25f); }
    alvoX = sinf(agora * 0.0012f) * 45.0f;
    alvoY = 6;
    alvoPulo *= 0.4f;
  }
  pulo = suave(pulo, alvoPulo, 0.5f);

  if (expr != DORMINDO && c != 3 && agora > proxOlhada) {
    if (random(100) < 35) { alvoX = 0; alvoY = 0; }
    else { alvoX = random(-60, 61); alvoY = random(-20, 21); }
    proxOlhada = agora + random(1200, 4000);
  }
  if (tremor > 0.5f) { olharX += random(-100, 101) * tremor / 100.0f; olharY += random(-100, 101) * tremor / 200.0f; }
  if (expr == DORMINDO) { alvoX = 0; alvoY = 18; }

  if (expr != DORMINDO && fasePiscada == 0 && agora > proxPiscada) {
    fasePiscada = 1;
    proxPiscada = agora + (c == 1 ? random(1200, 3000) : c == 3 ? random(4000, 9000) : random(2000, 6000));
  }
  if (fasePiscada == 1) { abertura -= velPiscada; if (abertura <= 0.05) { abertura = 0.05; fasePiscada = 2; } }
  else if (fasePiscada == 2) { abertura += velPiscada; if (abertura >= aAbre) { abertura = aAbre; fasePiscada = 0; } }
  else abertura = suave(abertura, aAbre, 0.12);

  olharX = suave(olharX, alvoX, 0.18);
  olharY = suave(olharY, alvoY, 0.18);
  escala = suave(escala, alvoEscala, 0.25);
  feliz  = suave(feliz,  aF, 0.2);
  bravo  = suave(bravo,  aB, 0.2);
  triste = suave(triste, aT, 0.2);

  // faixa aparece com o celular conectado (e o mascote acordado)
  faixaVisivel = btConectado && expr != DORMINDO;
  float baseY = faixaVisivel ? 122 : H / 2;
  if (temChapeu(acessAtual()) && expr != DORMINDO) baseY += 18;      // abre espaco pro chapeu
  centroY = suave(centroY, baseY, 0.15);
  float alvoTam = (temChapeu(acessAtual()) && expr != DORMINDO) ? 0.86f : 1.0f;
  tamAcess = suave(tamAcess, alvoTam, 0.15);
}

// ---------- Faixa da musica ----------
void iconePrev(int cx, int cy, uint16_t c) {
  tela->fillRect(cx - 12, cy - 10, 4, 20, c);
  tela->fillTriangle(cx + 10, cy - 10, cx + 10, cy + 10, cx - 7, cy, c);
}
void iconeNext(int cx, int cy, uint16_t c) {
  tela->fillRect(cx + 8, cy - 10, 4, 20, c);
  tela->fillTriangle(cx - 10, cy - 10, cx - 10, cy + 10, cx + 7, cy, c);
}
void iconePlayPause(int cx, int cy, uint16_t c) {
  if (tocando) { tela->fillRect(cx - 9, cy - 11, 6, 22, c); tela->fillRect(cx + 3, cy - 11, 6, 22, c); }
  else         tela->fillTriangle(cx - 8, cy - 12, cx - 8, cy + 12, cx + 12, cy, c);
}

void desenharFaixa() {
  if (!faixaVisivel) return;
  int cyF = FAIXA_Y + FAIXA_H / 2;
  tela->drawFastHLine(10, FAIXA_Y - 4, W - 20, corFaixa);

  if (millis() < volumeAte) {
    // aviso de volume no lugar do nome
    tela->setTextSize(2);  tela->setTextColor(corTexto2);
    tela->setCursor(TXT_X, cyF - 22);  tela->print("VOLUME");
    int bw = TXT_W;
    tela->drawRoundRect(TXT_X, cyF + 2, bw, 16, 6, corFaixa);
    tela->fillRoundRect(TXT_X + 2, cyF + 4, (bw - 4) * volume / 100, 12, 5, corOlho);
  } else {
    String t = titulo, a = artista;
    if (t.length() == 0 || t == "Not Provided") { t = "MBG Som"; a = tocando ? "Tocando" : "Pausado"; }
    t = semAcento(t);  a = semAcento(a);

    // titulo (rola se nao couber)
    tela->setTextSize(2);  tela->setTextColor(corTexto);
    int larguraT = t.length() * 12;
    int x = TXT_X;
    if (larguraT > TXT_W) {
      rolagem += 1.2f;
      if (rolagem > larguraT + 40) rolagem = 0;
      x = TXT_X - (int)rolagem;
      tela->setCursor(x + larguraT + 40, cyF - 22);  tela->print(t);   // repete para dar volta
    } else rolagem = 0;
    tela->setCursor(x, cyF - 22);  tela->print(t);

    tela->setTextSize(2);  tela->setTextColor(corTexto2);
    if ((int)a.length() * 12 > TXT_W) a = a.substring(0, TXT_W / 12 - 2) + "..";
    tela->setCursor(TXT_X, cyF + 4);  tela->print(a);
  }

  // area dos botoes por cima do texto que rolou
  tela->fillRect(0, FAIXA_Y - 2, TXT_X - 2, FAIXA_H + 2, RGB565_BLACK);
  tela->fillRect(BTN_X0 - 8, FAIXA_Y - 2, W - BTN_X0 + 8, FAIXA_H + 2, RGB565_BLACK);

  if (millis() > botaoAte) botaoAceso = -1;
  for (int i = 0; i < 3; i++) {
    int cx = BTN_X0 + i * BTN_W + BTN_W / 2;
    if (botaoAceso == i) tela->fillCircle(cx, cyF, 24, corFaixa);
    uint16_t c = (botaoAceso == i) ? corOlho : corBotao;
    if (i == 0) iconePrev(cx, cyF, c);
    if (i == 1) iconePlayPause(cx, cyF, c);
    if (i == 2) iconeNext(cx, cyF, c);
  }
}


// ---------- Acessorios: desenhados em volta dos olhos (se mexem junto) ----------
uint16_t rgb(uint8_t r, uint8_t g, uint8_t b) { return tela->color565(r, g, b); }

void estrela(int x, int y, int r, uint16_t c) {           // estrela de 5 pontas simples
  for (int i = 0; i < 5; i++) {
    float a1 = -PI / 2 + i * 2 * PI / 5, a2 = a1 + 2 * PI / 5;
    tela->fillTriangle(x, y, x + cosf(a1) * r, y + sinf(a1) * r, x + cosf(a1 + PI / 5) * r * 0.45f, y + sinf(a1 + PI / 5) * r * 0.45f, c);
    tela->fillTriangle(x, y, x + cosf(a2) * r, y + sinf(a2) * r, x + cosf(a2 - PI / 5) * r * 0.45f, y + sinf(a2 - PI / 5) * r * 0.45f, c);
  }
}
void coracao(int x, int y, int r, uint16_t c) {
  tela->fillCircle(x - r / 2, y, r / 2 + 1, c);
  tela->fillCircle(x + r / 2, y, r / 2 + 1, c);
  tela->fillTriangle(x - r, y + 2, x + r, y + 2, x, y + r + 4, c);
}
void brilho4(int x, int y, int r, uint16_t c) {           // brilho de 4 pontas
  tela->fillTriangle(x - r, y, x + r, y, x, y - r * 0.25f, c);
  tela->fillTriangle(x - r, y, x + r, y, x, y + r * 0.25f, c);
  tela->fillTriangle(x, y - r, x, y + r, x - r * 0.25f, y, c);
  tela->fillTriangle(x, y - r, x, y + r, x + r * 0.25f, y, c);
}
void linhaGrossa(int x0, int y0, int x1, int y1, int g, uint16_t c) {
  for (int i = -g / 2; i <= g / 2; i++) { tela->drawLine(x0 + i, y0, x1 + i, y1, c); tela->drawLine(x0, y0 + i, x1, y1 + i, c); }
}
void corrente(int hx, int yb, uint16_t c) {               // corrente de ouro embaixo dos olhos
  for (int i = -7; i <= 7; i++) {
    float t = i / 7.0f;
    int x = hx + t * 150, y = yb + (1 - t * t) * 28;
    tela->fillCircle(x, y, 5, c);
    tela->fillCircle(x, y, 2, RGB565_BLACK);
  }
  tela->fillRoundRect(hx - 12, yb + 30, 24, 28, 5, c);     // pingente
}

// referencia: centro da cabeca (hx) e topo dos olhos (y0), ja com pulo e olhar
void posCabeca(int &hx, int &y0, int &yb, float &s) {
  s = escala * tamAcess;
  hx = W / 2 + olharX;
  float cy = centroY + olharY - pulo;
  y0 = cy - OLHO_A * s / 2;                                // topo dos olhos (sem piscar)
  yb = cy + OLHO_A * s / 2;                                // base dos olhos
}

// partes que ficam ATRAS dos olhos
void acessorioAtras(int a) {
  int hx, y0, yb; float s;  posCabeca(hx, y0, yb, s);
  if (a == A_COURO) {                                      // chapeu de couro nordestino (meia-lua com estrelas)
    uint16_t couro = rgb(150, 90, 40), escuro = rgb(95, 55, 25);
    tela->fillEllipse(hx, y0 - 8, 175 * s, 80 * s, couro);
    tela->fillEllipse(hx, y0 + 40 * s, 165 * s, 62 * s, RGB565_BLACK);   // recorta a meia-lua
    for (int i = -1; i <= 1; i++) estrela(hx + i * 70 * s, y0 - 52 * s + abs(i) * 14 * s, 13 * s, rgb(255, 210, 60));
    tela->drawFastHLine(hx - 150 * s, y0 - 22 * s, 300 * s, escuro);
  }
  if (a == A_FONES) {                                      // arco dos fones passa por tras
    uint16_t cinza = rgb(90, 90, 100);
    float cy = (y0 + yb) / 2;
    for (int r = 0; r < 9; r++) tela->drawEllipse(hx, cy, 175 * s + r, 125 * s + r, cinza);
    tela->fillRect(hx - 200 * s, cy, 400 * s, 140 * s, RGB565_BLACK);  // so a metade de cima do arco
  }
}

// partes que ficam NA FRENTE dos olhos
void acessorioFrente(int a) {
  int hx, y0, yb; float s;  posCabeca(hx, y0, yb, s);
  unsigned long t = millis();
  switch (a) {
    case A_BONE: {                                         // bone de aba reta, meio de lado (rap)
      uint16_t c = rgb(200, 30, 40), aba = rgb(25, 25, 30);
      tela->fillRoundRect(hx - 120 * s, y0 - 62 * s, 240 * s, 82 * s, 40 * s, c);
      tela->fillRect(hx - 120 * s, y0 - 10 * s, 240 * s, 22 * s, c);
      tela->fillRoundRect(hx + 40 * s, y0 + 4 * s, 170 * s, 20 * s, 8 * s, aba);   // aba virada pro lado
      tela->fillCircle(hx, y0 - 62 * s, 7 * s, aba);
      tela->drawFastVLine(hx, y0 - 58 * s, 60 * s, rgb(150, 20, 30));
      corrente(hx, yb + 4, rgb(240, 190, 40));
      break;
    }
    case A_COWBOY: {                                       // chapeu de cowboy (sertanejo / country)
      uint16_t c = rgb(170, 110, 55), faixa = rgb(90, 55, 25);
      tela->fillEllipse(hx, y0 + 6 * s, 200 * s, 24 * s, c);                       // aba
      tela->fillEllipse(hx - 185 * s, y0 - 6 * s, 30 * s, 20 * s, c);              // aba virada pra cima
      tela->fillEllipse(hx + 185 * s, y0 - 6 * s, 30 * s, 20 * s, c);
      tela->fillRoundRect(hx - 85 * s, y0 - 78 * s, 170 * s, 86 * s, 34 * s, c);   // copa
      tela->fillTriangle(hx - 25 * s, y0 - 80 * s, hx + 25 * s, y0 - 80 * s, hx, y0 - 58 * s, faixa); // amassado
      tela->fillRect(hx - 85 * s, y0 - 12 * s, 170 * s, 12 * s, faixa);            // faixa
      // fivela dourada embaixo dos olhos
      uint16_t ouro = rgb(240, 190, 40);
      tela->fillRoundRect(hx - 34 * s, yb + 18, 68 * s, 40 * s, 8, ouro);
      tela->fillRoundRect(hx - 22 * s, yb + 26, 44 * s, 24 * s, 5, rgb(120, 80, 20));
      estrela(hx, yb + 38, 9 * s, ouro);
      break;
    }
    case A_GAUCHO: {                                       // chapeu gaucho de aba larga + barbicacho + cuia
      uint16_t c = rgb(30, 30, 35), faixa = rgb(150, 150, 160);
      linhaGrossa(hx - 160 * s, y0 + 10 * s, hx, yb + 26, 2, rgb(120, 90, 60));    // barbicacho
      linhaGrossa(hx + 160 * s, y0 + 10 * s, hx, yb + 26, 2, rgb(120, 90, 60));
      tela->fillEllipse(hx, y0 + 6 * s, 210 * s, 18 * s, c);                       // aba reta e larga
      tela->fillRoundRect(hx - 78 * s, y0 - 44 * s, 156 * s, 52 * s, 10 * s, c);   // copa baixa e reta
      tela->fillRect(hx - 78 * s, y0 - 6 * s, 156 * s, 9 * s, faixa);
      // cuia de chimarrao do lado
      int cx = W - 42, cy = faixaVisivel ? 205 : 245;
      tela->fillCircle(cx, cy, 30, rgb(120, 75, 35));
      tela->fillRect(cx - 30, cy - 34, 60, 22, RGB565_BLACK);
      tela->fillEllipse(cx, cy - 12, 26, 9, rgb(60, 140, 50));                     // erva
      linhaGrossa(cx + 6, cy - 12, cx + 26, cy - 62, 3, rgb(200, 200, 210));       // bomba
      tela->fillRoundRect(cx + 20, cy - 70, 12, 10, 3, rgb(200, 200, 210));
      break;
    }
    case A_PANAMA: {                                       // chapeu panama (samba / pagode)
      uint16_t c = rgb(235, 225, 195), faixa = rgb(25, 25, 30);
      tela->fillEllipse(hx + 6 * s, y0 + 4 * s, 160 * s, 16 * s, c);
      tela->fillRoundRect(hx - 70 * s, y0 - 58 * s, 150 * s, 64 * s, 24 * s, c);
      tela->fillTriangle(hx - 15 * s, y0 - 60 * s, hx + 30 * s, y0 - 60 * s, hx + 8 * s, y0 - 44 * s, rgb(200, 190, 160));
      tela->fillRect(hx - 70 * s, y0 - 16 * s, 150 * s, 12 * s, faixa);
      break;
    }
    case A_BOINA: {                                        // boina (MPB / bossa / jazz)
      uint16_t c = rgb(120, 25, 35);
      tela->fillEllipse(hx - 20 * s, y0 - 10 * s, 130 * s, 36 * s, c);
      tela->fillRect(hx - 24 * s, y0 - 56 * s, 7 * s, 12 * s, c);
      break;
    }
    case A_RASTA: {                                        // gorro rasta (reggae)
      tela->fillRoundRect(hx - 120 * s, y0 - 74 * s, 240 * s, 92 * s, 44 * s, rgb(0, 150, 60));
      tela->fillRect(hx - 118 * s, y0 - 30 * s, 236 * s, 16 * s, rgb(250, 210, 0));
      tela->fillRoundRect(hx - 122 * s, y0 - 12 * s, 244 * s, 24 * s, 8 * s, rgb(210, 30, 30));
      break;
    }
    case A_FONES: {                                        // conchas dos fones (eletronica)
      float cy = (y0 + yb) / 2;
      uint16_t c = rgb(35, 35, 45), luz = corOlhoAgora;
      tela->fillRoundRect(hx - 200 * s, cy - 45 * s, 42 * s, 90 * s, 14 * s, c);
      tela->fillRoundRect(hx + 158 * s, cy - 45 * s, 42 * s, 90 * s, 14 * s, c);
      tela->fillRoundRect(hx - 194 * s, cy - 30 * s, 8 * s, 60 * s, 4, luz);
      tela->fillRoundRect(hx + 186 * s, cy - 30 * s, 8 * s, 60 * s, 4, luz);
      break;
    }
    case A_OCULOS: {                                       // oculos de sol + corrente (funk)
      uint16_t ouro = rgb(240, 190, 40);
      float esc = escala * tamAcess;
      for (int lado = -1; lado <= 1; lado += 2) {
        int cx = W / 2 + lado * OLHO_DIST * tamAcess / 2 + olharX;
        int w = OLHO_L * esc + 26, h = OLHO_A * esc * 0.62f;
        int cy = (y0 + yb) / 2 - 6;
        for (int k = 0; k < 6; k++) tela->drawRoundRect(cx - w / 2 - k, cy - h / 2 - k, w + 2 * k, h + 2 * k, 18, ouro);
        linhaGrossa(cx - w / 4, cy - h / 3, cx - w / 8, cy - h / 6, 2, RGB565_WHITE);   // reflexo
      }
      tela->fillRect(W / 2 + olharX - 20, (y0 + yb) / 2 - 20, 40, 6, ouro);           // ponte
      corrente(hx, yb + 4, ouro);
      break;
    }
    case A_AUREOLA: {                                      // aureola (gospel)
      uint16_t c = rgb(255, 225, 90);
      int yy = y0 - 40 * s + sinf(t * 0.003f) * 4;
      for (int k = 0; k < 6; k++) tela->drawEllipse(hx, yy, 95 * s - k, 20 * s - k / 2, c);
      break;
    }
    case A_CHIFRES: {                                      // chifrinhos (rock / metal)
      uint16_t c = rgb(220, 30, 30);
      tela->fillTriangle(hx - 120 * s, y0 + 4 * s, hx - 70 * s, y0 + 4 * s, hx - 135 * s, y0 - 60 * s, c);
      tela->fillTriangle(hx + 120 * s, y0 + 4 * s, hx + 70 * s, y0 + 4 * s, hx + 135 * s, y0 - 60 * s, c);
      break;
    }
    case A_CORACOES: {                                     // coracoes subindo (romantica)
      for (int i = 0; i < 5; i++) {
        float fase = fmodf(t / 2600.0f + i * 0.2f, 1.0f);
        int x = (i % 2 ? W - 60 : 60) + sinf(fase * 6 + i) * 18;
        int y = H - 70 - fase * (H - 60);
        coracao(x, y, 10 + (i % 3) * 3, rgb(255, 60 + i * 20, 120));
      }
      break;
    }
    case A_ESTRELAS: {                                     // brilhos piscando (pop)
      for (int i = 0; i < 6; i++) {
        float f = (sinf(t * 0.004f + i * 1.7f) + 1) / 2;
        int x = (i * 83 + 40) % (W - 40) + 20, y = 30 + (i * 57) % 180;
        if (abs(x - hx) < 170 && y > y0 - 10) continue;     // nao cobre os olhos
        brilho4(x, y, 6 + f * 10, rgb(255, 255, 160 + f * 95));
      }
      break;
    }
    case A_TIROLES: {                                      // chapeu tirolês com pena (bandinha alema)
      uint16_t c = rgb(40, 95, 50), faixa = rgb(150, 30, 30);
      tela->fillEllipse(hx, y0 + 6 * s, 150 * s, 16 * s, c);                       // aba curta
      tela->fillTriangle(hx - 85 * s, y0 + 4 * s, hx + 85 * s, y0 + 4 * s, hx - 10 * s, y0 - 74 * s, c); // copa pontuda
      tela->fillRoundRect(hx - 80 * s, y0 - 48 * s, 160 * s, 54 * s, 18 * s, c);
      tela->fillRect(hx - 80 * s, y0 - 10 * s, 160 * s, 12 * s, faixa);           // cordao vermelho
      for (int k = 0; k < 4; k++)                                                  // pena
        linhaGrossa(hx + 55 * s, y0 - 6 * s, hx + 110 * s - k * 6, y0 - 95 * s + k * 4, 2, k < 2 ? rgb(230, 230, 230) : rgb(120, 120, 120));
      tela->fillCircle(hx + 52 * s, y0 - 4 * s, 7 * s, rgb(240, 190, 40));          // broche
      break;
    }
    default: break;
  }
}

int acessDoGenero(String g) {
  g.toLowerCase();
  struct { const char *k; int a; } mapa[] = {
    {"gauch", A_GAUCHO}, {"nativis", A_GAUCHO}, {"tradicionalis", A_GAUCHO}, {"chamam", A_GAUCHO}, {"vaneir", A_GAUCHO}, {"milonga", A_GAUCHO},
    {"bandinh", A_TIROLES}, {"polk", A_TIROLES}, {"polca", A_TIROLES}, {"schlager", A_TIROLES}, {"oktober", A_TIROLES}, {"volksmus", A_TIROLES}, {"blasmus", A_TIROLES},
    {"sertanej", A_COWBOY}, {"country", A_COWBOY}, {"arrocha", A_COWBOY}, {"viola", A_COWBOY},
    {"forr", A_COURO}, {"xote", A_COURO}, {"baiao", A_COURO}, {"piseiro", A_COURO}, {"pisadinha", A_COURO}, {"nordest", A_COURO},
    {"hip-hop", A_BONE}, {"hip hop", A_BONE}, {"rap", A_BONE}, {"trap", A_BONE}, {"drill", A_BONE},
    {"funk", A_OCULOS},
    {"reggae", A_RASTA}, {"ska", A_RASTA},
    {"pagode", A_PANAMA}, {"samba", A_PANAMA}, {"choro", A_PANAMA},
    {"mpb", A_BOINA}, {"bossa", A_BOINA}, {"jazz", A_BOINA}, {"blues", A_BOINA}, {"soul", A_BOINA}, {"r&b", A_BOINA},
    {"gospel", A_AUREOLA}, {"crist", A_AUREOLA}, {"christian", A_AUREOLA}, {"worship", A_AUREOLA}, {"louvor", A_AUREOLA},
    {"metal", A_CHIFRES}, {"rock", A_CHIFRES}, {"punk", A_CHIFRES}, {"grunge", A_CHIFRES},
    {"eletr", A_FONES}, {"electr", A_FONES}, {"dance", A_FONES}, {"house", A_FONES}, {"techno", A_FONES}, {"trance", A_FONES}, {"edm", A_FONES},
    {"romant", A_CORACOES}, {"love", A_CORACOES},
    {"pop", A_ESTRELAS}, {"axe", A_ESTRELAS},
  };
  g = semAcento(g);
  if (g.length() == 0) return A_NENHUM;
  for (auto &m : mapa) if (g.indexOf(m.k) >= 0) return m.a;
  return A_NENHUM;
}

void desenhar() {
  tela->fillScreen(RGB565_BLACK);
  int a = (expr == DORMINDO) ? A_NENHUM : acessAtual();
  // eletronica: olhos mudando de cor (neon)
  if (a == A_FONES && tocando) {
    float h = fmodf(millis() / 4000.0f, 1.0f) * 6;
    int i = (int)h;  float f = h - i;  uint8_t q = 255 * (1 - f), u = 255 * f;
    uint8_t r[] = {255, q, 0, 0, u, 255}, g[] = {u, 255, 255, q, 0, 0}, b[] = {0, 0, u, 255, 255, q};
    corOlhoAgora = tela->color565(r[i], g[i], b[i]);
  } else corOlhoAgora = corOlho;
  acessorioAtras(a);
  desenharOlho(-1);
  desenharOlho(+1);
  acessorioFrente(a);
  desenharFaixa();
  tela->flush();
}

// ---------- Toque ----------
void tratarToque(int tx, int ty) {
  bool estavaDormindo = (expr == DORMINDO);
  acordar();
  if (faixaVisivel && !estavaDormindo && ty >= FAIXA_Y - 10 && tx >= BTN_X0) {
    int i = constrain((tx - BTN_X0) / BTN_W, 0, 2);
    botaoAceso = i;  botaoAte = millis() + 250;
    if (i == 0) Link.println("PREV");
    if (i == 1) Link.println(tocando ? "PAUSE" : "PLAY");
    if (i == 2) Link.println("NEXT");
    Serial.printf(">> botao %d\n", i);
    return;
  }
  if (!estavaDormindo) mudarExpressao(FELIZ, 1500);    // carinho
  alvoX = constrain((tx - W / 2) / 3, -60, 60);
  alvoY = constrain((ty - H / 2) / 4, -20, 20);
  proxOlhada = millis() + 1500;
}

// ---------- App (BLE) ----------
void enviarApp(const String &linha) {
  if (!appConectado || !bleTx) return;
  bleTx->setValue((uint8_t *)linha.c_str(), linha.length());
  bleTx->notify();
  delay(4);                                   // da tempo pro celular receber
}

class CbServidor : public BLEServerCallbacks {
  void onConnect(BLEServer *s) override    { appConectado = true; }
  void onDisconnect(BLEServer *s) override { appConectado = false; }
};
class CbRx : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *c) override {
    String v = c->getValue();
    std::lock_guard<std::mutex> trava(muxApp);
    filaApp += v;
    if (!v.endsWith("\n")) filaApp += "\n";
  }
};

void iniciarBLE() {
  BLEDevice::init((nomeMascote + " Painel").c_str());
  BLEDevice::setMTU(247);
  BLEServer *srv = BLEDevice::createServer();
  srv->setCallbacks(new CbServidor());
  BLEService *svc = srv->createService(BLE_SERVICO);
  bleTx = svc->createCharacteristic(BLE_TX, BLECharacteristic::PROPERTY_NOTIFY);
  bleTx->addDescriptor(new BLE2902());
  BLECharacteristic *rx = svc->createCharacteristic(BLE_RX, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rx->setCallbacks(new CbRx());
  svc->start();
  BLEAdvertising *adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(BLE_SERVICO);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();
}

int climaDoGenero(String g) {
  g = semAcento(g);  g.toLowerCase();
  if (g.length() == 0) return -1;
  const char *calma[]   = {"romant", "mpb", "bossa", "jazz", "blues", "classic", "gospel", "soul", "r&b", "acoust", "folk", "ambient", "lo-fi", "worship", "christian"};
  const char *pesada[]  = {"hip-hop", "hip hop", "rap", "trap", "metal", "rock", "drill", "dubstep", "bass", "punk", "grunge"};
  const char *animada[] = {"funk", "eletr", "electr", "dance", "house", "techno", "trance", "pagode", "pop", "reggaeton", "axe", "forro", "samba", "brega", "sertanejo", "arrocha", "latin", "disco", "edm", "gauch", "vaneir", "bandinh", "polca", "polka", "schlager"};
  for (auto k : calma)   if (g.indexOf(k) >= 0) return 3;
  for (auto k : pesada)  if (g.indexOf(k) >= 0) return 2;
  for (auto k : animada) if (g.indexOf(k) >= 0) return 1;
  return 0;
}

const char *NOME_EXPR[] = {"normal", "feliz", "bravo", "triste", "surpreso", "dormindo"};

void enviarEstadoS3() {
  enviarApp("NOME " + nomeMascote);
  enviarApp("COR " + String(corR) + " " + String(corG) + " " + String(corB));
  enviarApp("DORMIR " + String(DORMIR_APOS_MS / 60000));
  enviarApp("REACAO " + String((int)(REACAO_MUSICA * 500)));
  enviarApp("BRILHO " + String(brilho));
  enviarApp("EXPR " + String(NOME_EXPR[expr]));
  enviarApp("CLIMA " + String(climaGenero >= 0 ? climaGenero : clima) + " " + String(bpm));
  enviarApp("GENERO " + genero);
  enviarApp("TITLE " + titulo);
  enviarApp("ARTIST " + artista);
  enviarApp("ACESS " + String(acessFixo < 0 ? "auto" : NOME_ACESS[acessFixo]));
  enviarApp(String("ACESSATUAL ") + NOME_ACESS[acessAtual()]);
}

void aplicarBrilho() { ledcWrite(PIN_BL, map(brilho, 0, 100, 10, 255)); }

// comandos do app: os do mascote ficam no S3, o resto vai pro DevKit
void tratarApp(String l) {
  l.trim();
  if (!l.length()) return;
  int a, r, g, b;
  if (l.startsWith("EXPR ")) {
    String e = l.substring(5);  e.toLowerCase();
    for (int i = 0; i < 6; i++) if (e == NOME_EXPR[i]) { acordar(); mudarExpressao((Expressao)i, i == 0 || i == 5 ? 0 : 4000); }
    if (e == "piscar") fasePiscada = 1;
  }
  else if (sscanf(l.c_str(), "COR %d %d %d", &r, &g, &b) == 3) {
    corR = r; corG = g; corB = b;  corOlho = tela->color565(r, g, b);
    cfg.putUChar("r", r); cfg.putUChar("g", g); cfg.putUChar("b", b);
    enviarApp(l);
  }
  else if (l.startsWith("NOME ")) {
    nomeMascote = l.substring(5);  nomeMascote.trim();
    if (nomeMascote.length() > 20) nomeMascote = nomeMascote.substring(0, 20);
    cfg.putString("nome", nomeMascote);
    enviarApp("NOME " + nomeMascote);
  }
  else if (sscanf(l.c_str(), "DORMIR %d", &a) == 1) {
    DORMIR_APOS_MS = (unsigned long)constrain(a, 0, 60) * 60000UL;
    cfg.putInt("dormir", constrain(a, 0, 60));
    enviarApp("DORMIR " + String(constrain(a, 0, 60)));
  }
  else if (sscanf(l.c_str(), "REACAO %d", &a) == 1) {
    a = constrain(a, 0, 100);  REACAO_MUSICA = a / 500.0f;
    cfg.putInt("reacao", a);
    enviarApp("REACAO " + String(a));
  }
  else if (sscanf(l.c_str(), "BRILHO %d", &a) == 1) {
    brilho = constrain(a, 5, 100);  aplicarBrilho();
    cfg.putInt("brilho", brilho);
    enviarApp("BRILHO " + String(brilho));
  }
  else if (l.startsWith("GENERO")) {
    genero = l.length() > 7 ? l.substring(7) : "";
    genero.trim();
    climaGenero = climaDoGenero(genero);
    acessGenero = acessDoGenero(genero);
    Serial.printf("<< genero: '%s' -> clima %d, acessorio %s\n", genero.c_str(), climaGenero, NOME_ACESS[acessGenero]);
    enviarApp(String("ACESSATUAL ") + NOME_ACESS[acessAtual()]);
    enviarApp("CLIMA " + String(climaGenero >= 0 ? climaGenero : clima) + " " + String(bpm));
  }
  else if (l.startsWith("ACESS ")) {                 // ACESS auto | nenhum | bone | cowboy ...
    String n = l.substring(6);  n.trim();  n.toLowerCase();
    acessFixo = -1;
    for (int i = 0; i < A_TOTAL; i++) if (n == NOME_ACESS[i]) acessFixo = i;
    cfg.putInt("acess", acessFixo);
    enviarApp("ACESS " + String(acessFixo < 0 ? "auto" : NOME_ACESS[acessFixo]));
    enviarApp(String("ACESSATUAL ") + NOME_ACESS[acessAtual()]);
  }
  else if (l == "PING") { enviarApp("PONG"); return; }   // o app confere se a conexao esta viva
  else if (l == "GET") { enviarEstadoS3(); Link.println("GET"); }
  else Link.println(l);                         // audio: volume, EQ, sub, corte, play...
  Serial.printf("app> %s\n", l.c_str());
}

void lerApp() {
  if (appConectado != appEraConectado) {
    appEraConectado = appConectado;
    Serial.println(appConectado ? "== APP CONECTADO ==" : "== APP DESCONECTADO ==");
    if (appConectado) { acordar(); mudarExpressao(FELIZ, 1500); }
    else BLEDevice::startAdvertising();         // volta a aparecer pro app
  }
  String bloco;
  {
    std::lock_guard<std::mutex> trava(muxApp);
    bloco = filaApp;  filaApp = "";
  }
  int ini = 0;
  while (true) {
    int fim = bloco.indexOf('\n', ini);
    if (fim < 0) break;
    tratarApp(bloco.substring(ini, fim));
    ini = fim + 1;
  }
}

// ---------- Monitor Serial ----------
void lerSerial() {
  static String s;
  while (Serial.available()) {
    char c = Serial.read();
    if (c != '\n' && c != '\r') { s += c; continue; }
    s.trim(); s.toLowerCase();
    int r, g, b;
    if      (s == "normal")   mudarExpressao(NORMAL);
    else if (s == "feliz")    mudarExpressao(FELIZ);
    else if (s == "bravo")    mudarExpressao(BRAVO);
    else if (s == "triste")   mudarExpressao(TRISTE);
    else if (s == "surpreso") mudarExpressao(SURPRESO);
    else if (s == "dormir")   mudarExpressao(DORMINDO);
    else if (s == "piscar")   fasePiscada = 1;
    else if (sscanf(s.c_str(), "cor %d %d %d", &r, &g, &b) == 3) corOlho = tela->color565(r, g, b);
    else if (s.startsWith("acess ")) { acordar(); tratarApp("ACESS " + s.substring(6)); }
    else if (s.startsWith("genero ")) { acordar(); tratarApp("GENERO " + s.substring(7)); }
    else if (s.length()) { s.toUpperCase(); Link.println(s); }
    if (s.length()) Serial.printf(">> %s\n", s.c_str());
    s = "";
  }
}

// ---------- Mensagens do DevKit ----------
void tratarDevKit(char* l) {
  int a, b;
  ultimoRx = millis();
  if (!linkOk) { linkOk = true; Serial.println("== LINK OK com o DevKit =="); Link.println("GET"); }
  if (!strcmp(l, "PONG")) return;

  if (sscanf(l, "LVL %d %d", &a, &b) == 2) {           // nivel do som (nao imprime: chega 15x/s)
    nivelSub = a / 100.0f;  nivelPrin = b / 100.0f;
    static unsigned long ultLvlApp = 0;                // pro app: no maximo 5x por segundo
    if (millis() - ultLvlApp > 200) { ultLvlApp = millis(); enviarApp(String(l)); }
    return;
  }
  if (!strcmp(l, "BEAT")) {                             // batida da musica
    batida = 1.0f;
    if (clima == 1) { ladoBatida = -ladoBatida; alvoX = ladoBatida * 35; proxOlhada = millis() + 600; }
    return;
  }
  if (sscanf(l, "CLIMA %d %d", &a, &b) == 2) {
    clima = constrain(a, 0, 3);  bpm = b;
    Serial.printf("<< clima: %s  (%d BPM)\n", NOME_CLIMA[clima], bpm);
    enviarApp("CLIMA " + String(climaGenero >= 0 ? climaGenero : clima) + " " + String(bpm));
    return;
  }
  if (sscanf(l, "BT %d", &a) == 1) {
    if (a && !btConectado)      { acordar(); mudarExpressao(FELIZ, 2500); }
    else if (!a && btConectado) { mudarExpressao(TRISTE, 2500); }
    btConectado = a;
  }
  else if (sscanf(l, "PLAY %d", &a) == 1) { if (a) acordar(); tocando = a; }
  else if (sscanf(l, "VOL %d", &a) == 1) {
    if (volume >= 0 && a != volume) { volumeAte = millis() + 1500; acordar(); }
    volume = a;
  }
  else if (!strncmp(l, "TITLE ", 6))  {
    if (titulo != String(l + 6)) { genero = ""; climaGenero = -1; acessGenero = A_NENHUM; }   // musica nova: espera o genero do app
    titulo = l + 6; rolagem = 0;
  }
  else if (!strncmp(l, "ARTIST ", 7)) { artista = l + 7; }

  Serial.printf("<< %s\n", l);
  if (strncmp(l, "ANL", 3)) enviarApp(String(l));      // repassa o estado do DevKit pro app
}

void lerLink() {
  static char buf[128];
  static uint8_t n = 0;
  while (Link.available()) {
    char c = Link.read();
    if (c == '\r') continue;
    if (c == '\n') { buf[n] = 0; if (n) tratarDevKit(buf); n = 0; }
    else if (n < sizeof(buf) - 1) buf[n++] = c;
    else n = 0;
  }
  if (millis() - ultimoPing > 1000) { ultimoPing = millis(); Link.println("PING"); }
  if (linkOk && millis() - ultimoRx > 3000) { linkOk = false; Serial.println("== LINK PERDIDO (cabo?) =="); }
}

void setup() {
  Serial.begin(115200);
  if (!tela->begin()) Serial.println("ERRO: tela nao iniciou");
  tela->setRotation(1);
  tela->fillScreen(RGB565_BLACK);
  tela->flush();

  ledcAttach(PIN_BL, 5000, 8);
  ledcWrite(PIN_BL, 255);

  Wire.begin(TOUCH_SDA, TOUCH_SCL, 400000);
  Link.begin(LINK_BAUD, SERIAL_8N1, LINK_RX, LINK_TX);

  cfg.begin("mascote", false);
  nomeMascote = cfg.getString("nome", "MBG Som");
  corR = cfg.getUChar("r", 0);  corG = cfg.getUChar("g", 220);  corB = cfg.getUChar("b", 255);
  DORMIR_APOS_MS = (unsigned long)cfg.getInt("dormir", 1) * 60000UL;
  REACAO_MUSICA = cfg.getInt("reacao", 70) / 500.0f;
  brilho = cfg.getInt("brilho", 100);
  acessFixo = cfg.getInt("acess", -1);
  aplicarBrilho();
  iniciarBLE();

  corOlho   = tela->color565(corR, corG, corB);
  corOlhoAgora = corOlho;
  corTexto  = tela->color565(235, 235, 235);
  corTexto2 = tela->color565(120, 130, 140);
  corBotao  = tela->color565(200, 200, 200);
  corFaixa  = tela->color565(30, 45, 55);
  tela->setTextWrap(false);

  randomSeed(esp_random());
  proxPiscada = millis() + 1500;
  ultimaAtividade = millis();
  Serial.println("MBG S3 - etapa 5b pronta (acessorios)");
}

void loop() {
  static unsigned long ultimoFrame = 0, ultimoToque = 0;
  lerSerial();
  lerLink();
  lerApp();

  int tx, ty;
  if (lerToque(tx, ty) && millis() - ultimoToque > 350) {
    ultimoToque = millis();
    tratarToque(tx, ty);
  }

  if (millis() - ultimoFrame >= 30) {
    ultimoFrame = millis();
    atualizarAnimacao();
    desenhar();
  }
}
