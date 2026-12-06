// =============================================================
//  MBG Som - Caixinha com mascote  |  ETAPA 5: olhos + faixa + clima + BLE para o app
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
//    Qualquer outro texto vai pro DevKit: VOL 40 | PLAY | PAUSE | NEXT | PREV | GET ...
// =============================================================
#include <Arduino_GFX_Library.h>
#include <Wire.h>
#include <Preferences.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLE2902.h>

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
portMUX_TYPE muxApp = portMUX_INITIALIZER_UNLOCKED;
String filaApp;                               // linhas que chegaram do app (processadas no loop)

// genero vindo do app (o app descobre pela internet do celular)
String genero;
int climaGenero = -1;                         // -1 = sem genero -> usa o clima pelo som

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
uint16_t corOlho, corTexto, corTexto2, corBotao, corFaixa;

// ---------- Mascote ----------
const int OLHO_L = 110, OLHO_A = 130, OLHO_RAIO = 28, OLHO_DIST = 150;
bool faixaVisivel = false;
enum Expressao { NORMAL, FELIZ, BRAVO, TRISTE, SURPRESO, DORMINDO };
Expressao expr = NORMAL;
unsigned long exprAte = 0;
float olharX = 0, olharY = 0, alvoX = 0, alvoY = 0;
float escala = 1, alvoEscala = 1, abertura = 1;
float feliz = 0, bravo = 0, triste = 0;
float centroY = H / 2, pulo = 0;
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
  float w = OLHO_L * escala;
  float h = OLHO_A * escala * max(abertura, 0.06f);
  float cx = W / 2 + lado * OLHO_DIST / 2 + olharX;
  float cy = centroY + olharY - pulo;
  int x = cx - w / 2, y = cy - h / 2;
  int r = min((int)(OLHO_RAIO * escala), (int)(h / 2));
  tela->fillRoundRect(x, y, w, h, r, corOlho);

  if (feliz > 0.02) {
    float hh = OLHO_A * escala;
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
  centroY = suave(centroY, faixaVisivel ? 122 : H / 2, 0.15);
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

void desenhar() {
  tela->fillScreen(RGB565_BLACK);
  desenharOlho(-1);
  desenharOlho(+1);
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
    portENTER_CRITICAL(&muxApp);
    filaApp += v;
    if (!v.endsWith("\n")) filaApp += "\n";
    portEXIT_CRITICAL(&muxApp);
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
  g.toLowerCase();
  if (g.length() == 0) return -1;
  const char *calma[]   = {"romant", "mpb", "bossa", "jazz", "blues", "classic", "gospel", "soul", "r&b", "acoust", "folk", "ambient", "lo-fi", "worship", "christian"};
  const char *pesada[]  = {"hip-hop", "hip hop", "rap", "trap", "metal", "rock", "drill", "dubstep", "bass", "punk", "grunge"};
  const char *animada[] = {"funk", "eletr", "electr", "dance", "house", "techno", "trance", "pagode", "pop", "reggaeton", "axe", "forro", "samba", "brega", "sertanejo", "arrocha", "latin", "disco", "edm"};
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
    Serial.printf("<< genero: '%s' -> clima %d\n", genero.c_str(), climaGenero);
    enviarApp("CLIMA " + String(climaGenero >= 0 ? climaGenero : clima) + " " + String(bpm));
  }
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
  portENTER_CRITICAL(&muxApp);
  bloco = filaApp;  filaApp = "";
  portEXIT_CRITICAL(&muxApp);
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
    if (titulo != String(l + 6)) { genero = ""; climaGenero = -1; }   // musica nova: espera o genero do app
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
  aplicarBrilho();
  iniciarBLE();

  corOlho   = tela->color565(corR, corG, corB);
  corTexto  = tela->color565(235, 235, 235);
  corTexto2 = tela->color565(120, 130, 140);
  corBotao  = tela->color565(200, 200, 200);
  corFaixa  = tela->color565(30, 45, 55);
  tela->setTextWrap(false);

  randomSeed(esp_random());
  proxPiscada = millis() + 1500;
  ultimaAtividade = millis();
  Serial.println("MBG S3 - etapa 4 pronta");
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
