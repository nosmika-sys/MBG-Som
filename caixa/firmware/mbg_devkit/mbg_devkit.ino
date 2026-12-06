// =============================================================
//  MBG Som - DevKit (parte de AUDIO) - link por cabo com o S3
//  ESP32 DevKit WROOM-32  |  Bluetooth A2DP -> PROCESSADOR -> I2S -> PCM5102
//
//  Processador (sempre ligado):
//    1) folga ajustavel (padrao 9 dB), salva na memoria
//    2) equalizador de 10 bandas (31 Hz .. 16 kHz)
//    3) divisor de frequencia (crossover Linkwitz-Riley 24 dB/oit):
//         saida L (esquerda) = principal (mono, com passa-alta)
//         saida R (direita)  = SUBWOOFER (mono, passa-baixa)
//    4) limitadores de pico separados (principal e sub) em -1 dBFS
//  Saida 16 bits com dither. Segue a taxa do celular (44,1 ou 48 kHz).
//
//  Diagnostico pelo Monitor Serial do S3:
//    STATS     -> taxa, falhas de audio, maior atraso
//  Envia ao S3: LVL sub principal (0..100) ~15x/s | BEAT a cada batida | CLIMA c bpm (0 normal,1 animada,2 pesada,3 calma)
//    BYPASS 1  -> desliga o processamento (so para comparar)  | BYPASS 0 volta
//    FOLGA 9   -> folga em dB (0..20); quanto maior, mais baixo e mais limpo
//    CORTE 100 -> corte sub/principal (40..200 Hz); padrao 100: sub ate 100 Hz, medio a partir de 100 Hz
//    SUB 0     -> nivel do sub em dB (-12..+12); padrao 0
//    PRIN -15  -> nivel da saida principal em dB (-20..+6); padrao -15
//    FASE 1    -> inverte a fase do sub (0 normal)
//    PA 1      -> passa-alta na principal (0 = principal com grave cheio)
//
//  Placa: "ESP32 Dev Module" | Partition: Huge APP | Core Debug: None
// =============================================================
#include "AudioTools.h"
#include "BluetoothA2DPSinkQueued.h"
#include "esp_bt.h"
#include <Preferences.h>

#define LINK_RX   16   // RX2  <- TX do S3 (IO17)
#define LINK_TX   17   // TX2  -> RX do S3 (IO18)
#define LINK_BAUD 115200
#define I2S_BCK   26
#define I2S_WS    25
#define I2S_DATA  22

const float EQ_FREQ[10] = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
const float EQ_Q   = 1.0f;
const float LIMIAR = 0.89f;    // -1 dBFS

struct Biquad { float b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0; };
struct Estado { float z1 = 0, z2 = 0; };

class ProcessadorMBG : public AudioOutput {
public:
  ProcessadorMBG(I2SStream &saida) : out(saida) {}

  // diagnostico
  volatile uint32_t falhas = 0, maiorAtrasoMs = 0, taxaAtual = 44100;
  volatile bool bypass = false;
  volatile float folga = 0.355f;   // 9 dB
  volatile float picoSub = 0, picoPrin = 0;   // nivel do som para o mascote (lido pelo loop)

  // ---- analise do "clima" da musica (para o mascote) ----
  // 0 normal | 1 animada | 2 pesada | 3 calma
  volatile int clima = 0, bpm = 0;
  volatile uint32_t batidas = 0;              // contador de batidas detectadas
  volatile float dbgNivel = 0, dbgGraves = 0;  // diagnostico (ANL)

  void setFolgaDb(float db) { folga = powf(10.0f, -db / 20.0f); }

  // crossover
  volatile float corteHz = 100, subLin = 1.0f;
  volatile bool faseInv = false, passaAlta = true;
  void setCorte(float hz)  { corteHz = hz; mudou = true; }
  void setSubDb(float db)  { subLin = powf(10.0f, db / 20.0f); }
  volatile float prinLin = 0.178f;                      // nivel da principal (padrao -15 dB)
  void setPrinDb(float db) { prinLin = powf(10.0f, db / 20.0f); }

  void setEQ(int banda, int ganhoDb) {
    portENTER_CRITICAL(&mux);
    ganhoPend[banda] = ganhoDb;
    mudou = true;
    portEXIT_CRITICAL(&mux);
  }

  // o Bluetooth avisa aqui quando o celular muda a taxa (44,1 / 48 kHz)
  void setAudioInfo(AudioInfo info) override {
    AudioOutput::setAudioInfo(info);
    if (info.sample_rate) novaTaxa = info.sample_rate;
  }

  size_t write(const uint8_t *data, size_t len) override {
    // mede atraso entre pacotes: atraso maior que o buffer = falha (estalo)
    uint32_t agora = millis();
    if (ultimo) {
      uint32_t d = agora - ultimo;
      if (d > maiorAtrasoMs) maiorAtrasoMs = d;
      if (d > 80) falhas++;
    }
    ultimo = agora;

    if (novaTaxa && novaTaxa != fs) {
      fs = novaTaxa;  taxaAtual = fs;
      out.setAudioInfo(AudioInfo(fs, 2, 16));
      mudou = true;
    }
    puxarAjustes();

    // O Bluetooth pode entregar pedacos que nao fecham um quadro (4 bytes).
    // Guardo a sobra para o proximo pacote: nunca perde amostra nem troca L/R.
    size_t pos = 0;
    while (pos < len) {
      sobra[nSobra++] = data[pos++];
      if (nSobra == 4) {
        int16_t l16, r16;
        memcpy(&l16, sobra, 2);  memcpy(&r16, sobra + 2, 2);
        nSobra = 0;
        processar(l16, r16, buf[nBuf * 2], buf[nBuf * 2 + 1]);
        if (++nBuf == BLOCO) { escreverTudo((uint8_t *)buf, BLOCO * 4); nBuf = 0; }
      }
    }
    if (nBuf) { escreverTudo((uint8_t *)buf, nBuf * 4); nBuf = 0; }
    return len;
  }

  int availableForWrite() override { return out.availableForWrite(); }

private:
  static const int BLOCO = 256;
  uint8_t sobra[4];  int nSobra = 0;  int nBuf = 0;
  float limP = 1.0f, limS = 1.0f;                       // limitadores separados (principal / sub)
  float ataque = 1.0f - expf(-1.0f / (0.0005f * 44100.0f));   // 0,5 ms: segura sem "estalar"

  // garante que tudo vai pro I2S (nada de amostra perdida)
  void escreverTudo(const uint8_t *p, size_t n) {
    while (n) {
      size_t w = out.write(p, n);
      if (w == 0) { delay(1); continue; }
      p += w;  n -= w;
    }
  }

  static inline float limitar(float x, float &g, float atk, float rel) {
    float pico = fabsf(x);
    float alvo = (pico > LIMIAR) ? LIMIAR / pico : 1.0f;
    if (alvo < g) g += (alvo - g) * atk;      // ataque rapido, mas suave
    else          g += (alvo - g) * rel;      // liberacao lenta
    float y = x * g;
    // seguranca final: curva suave so acima do limiar (nunca corta seco)
    if (y >  LIMIAR) y =  LIMIAR + (1 - LIMIAR) * tanhf((y - LIMIAR) / (1 - LIMIAR));
    if (y < -LIMIAR) y = -LIMIAR - (1 - LIMIAR) * tanhf((-y - LIMIAR) / (1 - LIMIAR));
    return y;
  }

  // ---- analise: quadros de 512 amostras (~12 ms) ----
  float accM = 0, accS = 0, accP = 0;  int nQ = 0;
  float mediaBeat = 0, eLongo = 0, sLongo = 0, pLongo = 0;
  uint32_t amostras = 0, ultBatida = 0;
  int intervalos[8] = {0};  int nInt = 0, iInt = 0;
  int quadrosSeg = 0, candidato = 0, repet = 0;

  void analisar(float mono, float sub, float prin) {
    amostras++;
    float s = sub / (subLin + 1e-9f), p = prin / (prinLin + 1e-9f);   // tira o nivel do usuario
    accM += mono * mono;  accS += s * s;  accP += p * p;
    if (++nQ < 512) return;
    float k = 1.0f / (512.0f * folga * folga);
    float eM = accM * k, eS = accS * k, eP = accP * k;
    accM = accS = accP = 0;  nQ = 0;

    // batida = grave subindo forte acima da media recente
    uint32_t agoraMs = (uint32_t)((uint64_t)amostras * 1000 / fs);
    if (eS > mediaBeat * 1.5f && eS > 1e-7f && agoraMs - ultBatida > 250) {
      uint32_t intv = agoraMs - ultBatida;
      ultBatida = agoraMs;
      batidas++;
      if (intv >= 300 && intv <= 1000) { intervalos[iInt] = intv; iInt = (iInt + 1) % 8; if (nInt < 8) nInt++; }
    }
    mediaBeat = mediaBeat * 0.98f + eS * 0.02f;
    eLongo = eLongo * 0.996f + eM * 0.004f;
    sLongo = sLongo * 0.996f + eS * 0.004f;
    pLongo = pLongo * 0.996f + eP * 0.004f;

    if (++quadrosSeg < 86) return;            // decide o clima 1x por segundo
    quadrosSeg = 0;
    if (agoraMs - ultBatida > 3000) { nInt = 0; iInt = 0; }   // sem batida ha 3 s
    int b = 0;
    if (nInt >= 4) {                          // mediana dos intervalos
      int v[8];  memcpy(v, intervalos, sizeof(v));
      for (int i = 0; i < nInt; i++) for (int j = i + 1; j < nInt; j++) if (v[j] < v[i]) { int x = v[i]; v[i] = v[j]; v[j] = x; }
      b = 60000 / v[nInt / 2];
    }
    bpm = b;
    float nivel = sqrtf(eLongo), graves = sLongo / (pLongo + 1e-6f);
    int c = 0;
    dbgNivel = nivel;  dbgGraves = graves;
    // tudo relativo (nao depende do volume do celular)
    if (b == 0)             c = (graves < 1.0f) ? 3 : 0;   // sem batida firme: calma se tiver pouco grave
    else if (b < 95)        c = (graves > 2.0f) ? 2 : 3;   // lenta: pesada se muito grave, senao calma
    else if (graves > 2.5f) c = 2;                         // muito grave
    else if (b >= 115)      c = 1;                         // rapida
    // so troca depois de 3 s seguidos no mesmo clima
    if (c == candidato) { if (++repet >= 3) clima = c; } else { candidato = c; repet = 0; }
  }

  uint32_t semente = 12345;
  inline float ruido() {                     // ruido branco -0,5..0,5 (LCG rapido)
    semente = semente * 1664525u + 1013904223u;
    return (int32_t)semente * (1.0f / 4294967296.0f);
  }

  void processar(int16_t inL, int16_t inR, int16_t &outL, int16_t &outR) {
    if (bypass) { outL = inL; outR = inR; return; }
    const float g = folga / 32768.0f;
    // +1e-18: evita numeros "denormais" nos filtros em trechos quietos (deixam o ESP32 lento)
    float l = inL * g + 1e-18f, r = inR * g + 1e-18f;
    for (int b = 0; b < 10; b++) {
      if (!ativo[b]) continue;
      l = passar(coef[b], estL[b], l);
      r = passar(coef[b], estR[b], r);
    }
    float mono = (l + r) * 0.5f;
    float sub  = passar(lp2, eLp2, passar(lp1, eLp1, mono)) * (faseInv ? -subLin : subLin);
    float prin = (passaAlta ? passar(hp2, eHp2, passar(hp1, eHp1, mono)) : mono) * prinLin;
    analisar(mono, sub, prin);
    // nivel para o mascote (relativo ao sinal de entrada, 0..1)
    float ns = fabsf(sub)  / (folga * subLin  + 1e-9f);
    float np = fabsf(prin) / (folga * prinLin + 1e-9f);
    if (ns > picoSub)  picoSub  = ns;
    if (np > picoPrin) picoPrin = np;
    prin = limitar(prin, limP, ataque, release);
    sub  = limitar(sub,  limS, ataque, release);
    // 16 bits com "dither" TPDF: trechos baixos ficam limpos, sem granulado
    float dP = (ruido() + ruido()), dS = (ruido() + ruido());
    outL = (int16_t)lrintf(constrain(prin * 32767.0f + dP, -32768.0f, 32767.0f));
    outR = (int16_t)lrintf(constrain(sub  * 32767.0f + dS, -32768.0f, 32767.0f));
  }
  I2SStream &out;
  int16_t buf[BLOCO * 2];
  uint32_t fs = 44100, ultimo = 0;
  volatile uint32_t novaTaxa = 0;
  float release = 1.0f - expf(-1.0f / (0.120f * 44100.0f));
  Biquad coef[10];
  Estado estL[10], estR[10];
  Biquad lp1, lp2, hp1, hp2;             // Linkwitz-Riley = 2 Butterworth em serie
  Estado eLp1, eLp2, eHp1, eHp2;
  bool ativo[10] = {false};
  int ganho[10] = {0}, ganhoPend[10] = {0};
  volatile bool mudou = false;
  portMUX_TYPE mux = portMUX_INITIALIZER_UNLOCKED;

  static inline float passar(const Biquad &c, Estado &s, float x) {
    float y = c.b0 * x + s.z1;
    s.z1 = c.b1 * x - c.a1 * y + s.z2;
    s.z2 = c.b2 * x - c.a2 * y;
    return y;
  }

  Biquad calcular(float f, float g) {          // peaking EQ (RBJ)
    Biquad c;
    if (g == 0 || f >= fs * 0.45f) return c;
    float A = powf(10.0f, g / 40.0f);
    float w = 2.0f * PI * f / fs;
    float al = sinf(w) / (2.0f * EQ_Q), cw = cosf(w), a0 = 1 + al / A;
    c.b0 = (1 + al * A) / a0;  c.b1 = (-2 * cw) / a0;  c.b2 = (1 - al * A) / a0;
    c.a1 = (-2 * cw) / a0;     c.a2 = (1 - al / A) / a0;
    return c;
  }

  Biquad butter(float f, bool alta) {      // Butterworth 2a ordem (Q 0,707)
    Biquad c;
    float w = 2.0f * PI * f / fs, cw = cosf(w), al = sinf(w) / (2.0f * 0.7071f), a0 = 1 + al;
    if (alta) { c.b0 = (1 + cw) / 2 / a0; c.b1 = -(1 + cw) / a0; }
    else      { c.b0 = (1 - cw) / 2 / a0; c.b1 =  (1 - cw) / a0; }
    c.b2 = c.b0;  c.a1 = -2 * cw / a0;  c.a2 = (1 - al) / a0;
    return c;
  }

  void puxarAjustes() {
    if (!mudou) return;
    int g[10];
    portENTER_CRITICAL(&mux);
    memcpy(g, ganhoPend, sizeof(g));
    mudou = false;
    portEXIT_CRITICAL(&mux);
    release = 1.0f - expf(-1.0f / (0.120f * fs));
    ataque  = 1.0f - expf(-1.0f / (0.0005f * fs));
    lp1 = lp2 = butter(corteHz, false);
    hp1 = hp2 = butter(corteHz, true);
    for (int b = 0; b < 10; b++) {
      bool on = (g[b] != 0);
      if (on && !ativo[b]) { estL[b] = Estado(); estR[b] = Estado(); }
      coef[b] = calcular(EQ_FREQ[b], g[b]);
      ativo[b] = on;
      ganho[b] = g[b];
    }
  }
};

I2SStream i2s;
ProcessadorMBG proc(i2s);
BluetoothA2DPSinkQueued a2dp(proc);
HardwareSerial Link(2);
Preferences mem;

// ---------- Estado e link com o S3 ----------
portMUX_TYPE muxTxt = portMUX_INITIALIZER_UNLOCKED;
volatile bool btConectado = false, btMudou = false;
volatile bool tocando = false, playMudou = false;
volatile int  volume = 60;  volatile bool volMudou = false;
char titulo[96] = "", artista[96] = "", album[96] = "", genero[64] = "";
volatile bool tituloMudou = false, artistaMudou = false, albumMudou = false, generoMudou = false;
int eqGanho[10] = {0};
int folgaDb = 9, corteHz = 100, subDb = 0, prinDb = -15, faseInv = 0, passaAlta = 1;

void aplicarVolume(int v) { a2dp.set_volume(map(v, 0, 100, 0, 127)); }

void onConexao(esp_a2d_connection_state_t s, void*) { btConectado = (s == ESP_A2D_CONNECTION_STATE_CONNECTED); btMudou = true; }
void onPlayStatus(esp_avrc_playback_stat_t s)       { tocando = (s == ESP_AVRC_PLAYBACK_PLAYING); playMudou = true; }
void onVolumeCelular(int v127)                      { volume = map(v127, 0, 127, 0, 100); volMudou = true; }
void onMetadata(uint8_t id, const uint8_t* txt) {
  portENTER_CRITICAL(&muxTxt);
  if (id == ESP_AVRC_MD_ATTR_TITLE)  { strlcpy(titulo,  (const char*)txt, sizeof(titulo));  tituloMudou  = true; }
  if (id == ESP_AVRC_MD_ATTR_ARTIST) { strlcpy(artista, (const char*)txt, sizeof(artista)); artistaMudou = true; }
  if (id == ESP_AVRC_MD_ATTR_ALBUM)  { strlcpy(album,   (const char*)txt, sizeof(album));   albumMudou   = true; }
  if (id == ESP_AVRC_MD_ATTR_GENRE)  { strlcpy(genero,  (const char*)txt, sizeof(genero));  generoMudou  = true; }
  portEXIT_CRITICAL(&muxTxt);
}

void enviarTexto(const char* chave, char* buf) {
  char copia[96];
  portENTER_CRITICAL(&muxTxt);
  strlcpy(copia, buf, sizeof(copia));
  portEXIT_CRITICAL(&muxTxt);
  for (char* p = copia; *p; p++) if (*p == '\n' || *p == '\r') *p = ' ';
  Link.printf("%s %s\n", chave, copia);
}
void enviarTudo() {
  Link.printf("BT %d\nVOL %d\nPLAY %d\n", btConectado, volume, tocando);
  enviarTexto("TITLE", titulo);
  enviarTexto("ARTIST", artista);
  enviarTexto("ALBUM", album);
  enviarTexto("GENRE", genero);
  for (int b = 0; b < 10; b++) Link.printf("EQ %d %d\n", b, eqGanho[b]);
  Link.printf("FOLGA %d\nCORTE %d\nSUB %d\nPRIN %d\nFASE %d\nPA %d\n", folgaDb, corteHz, subDb, prinDb, faseInv, passaAlta);
}

void tratarComando(char* l) {
  int a, b;
  if      (!strcmp(l, "PING"))  Link.println("PONG");
  else if (!strcmp(l, "GET"))   enviarTudo();
  else if (!strcmp(l, "PLAY"))  a2dp.play();
  else if (!strcmp(l, "PAUSE")) a2dp.pause();
  else if (!strcmp(l, "NEXT"))  a2dp.next();
  else if (!strcmp(l, "PREV"))  a2dp.previous();
  else if (!strcmp(l, "STATS")) {
    Link.printf("STATS taxa=%u falhas=%u maior_atraso=%ums bypass=%d\n",
                proc.taxaAtual, proc.falhas, proc.maiorAtrasoMs, proc.bypass);
    proc.falhas = 0;  proc.maiorAtrasoMs = 0;
  }
  else if (sscanf(l, "FOLGA %d", &a) == 1) {
    folgaDb = constrain(a, 0, 20);  proc.setFolgaDb(folgaDb);
    mem.putInt("folga", folgaDb);
    Link.printf("FOLGA %d\n", folgaDb);
  }
  else if (sscanf(l, "CORTE %d", &a) == 1) {
    corteHz = constrain(a, 40, 200);  proc.setCorte(corteHz);  mem.putInt("corte", corteHz);
    Link.printf("CORTE %d\n", corteHz);
  }
  else if (sscanf(l, "SUB %d", &a) == 1) {
    subDb = constrain(a, -12, 12);  proc.setSubDb(subDb);  mem.putInt("sub", subDb);
    Link.printf("SUB %d\n", subDb);
  }
  else if (sscanf(l, "PRIN %d", &a) == 1) {
    prinDb = constrain(a, -20, 6);  proc.setPrinDb(prinDb);  mem.putInt("prin", prinDb);
    Link.printf("PRIN %d\n", prinDb);
  }
  else if (sscanf(l, "FASE %d", &a) == 1) {
    faseInv = a ? 1 : 0;  proc.faseInv = faseInv;  mem.putInt("fase", faseInv);
    Link.printf("FASE %d\n", faseInv);
  }
  else if (sscanf(l, "PA %d", &a) == 1) {
    passaAlta = a ? 1 : 0;  proc.passaAlta = passaAlta;  mem.putInt("pa", passaAlta);
    Link.printf("PA %d\n", passaAlta);
  }
  else if (sscanf(l, "BYPASS %d", &a) == 1) { proc.bypass = a; Link.printf("BYPASS %d\n", a); }
  else if (sscanf(l, "VOL %d", &a) == 1) {
    volume = constrain(a, 0, 100);  aplicarVolume(volume);
    Link.printf("VOL %d\n", volume);
  }
  else if (sscanf(l, "EQ %d %d", &a, &b) == 2 && a >= 0 && a < 10) {
    eqGanho[a] = constrain(b, -12, 12);  proc.setEQ(a, eqGanho[a]);
    char k[6]; snprintf(k, sizeof(k), "eq%d", a); mem.putInt(k, eqGanho[a]);
    Link.printf("EQ %d %d\n", a, eqGanho[a]);
  }
  else Link.printf("ERR %s\n", l);
}

void lerLink() {
  static char buf[128];
  static uint8_t n = 0;
  while (Link.available()) {
    char c = Link.read();
    if (c == '\r') continue;
    if (c == '\n') { buf[n] = 0; if (n) tratarComando(buf); n = 0; }
    else if (n < sizeof(buf) - 1) buf[n++] = c;
    else n = 0;
  }
}

void setup() {
  Serial.begin(115200);
  Link.begin(LINK_BAUD, SERIAL_8N1, LINK_RX, LINK_TX);

  // ajustes salvos (folga e EQ)
  mem.begin("mbgsom", false);
  folgaDb = mem.getInt("folga", 9);
  proc.setFolgaDb(folgaDb);
  corteHz = mem.getInt("corte", 100);   proc.setCorte(corteHz);
  subDb   = mem.getInt("sub", 0);      proc.setSubDb(subDb);
  prinDb  = mem.getInt("prin", -15);    proc.setPrinDb(prinDb);
  faseInv = mem.getInt("fase", 0);     proc.faseInv = faseInv;
  passaAlta = mem.getInt("pa", 1);     proc.passaAlta = passaAlta;
  for (int b = 0; b < 10; b++) {
    char k[6]; snprintf(k, sizeof(k), "eq%d", b);
    eqGanho[b] = mem.getInt(k, 0);
    proc.setEQ(b, eqGanho[b]);
  }

  auto cfg = i2s.defaultConfig(TX_MODE);
  cfg.pin_bck = I2S_BCK;  cfg.pin_ws = I2S_WS;  cfg.pin_data = I2S_DATA;
  cfg.sample_rate = 44100;  cfg.channels = 2;  cfg.bits_per_sample = 16;
  cfg.buffer_count = 10;      // 10 x 512 quadros = ~115 ms de folga no I2S (20 KB)
  cfg.buffer_size  = 512;     // em quadros (max 1023)
  cfg.use_apll     = true;
  i2s.begin(cfg);

  esp_bt_controller_mem_release(ESP_BT_MODE_BLE);

  a2dp.set_on_connection_state_changed(onConexao);
  a2dp.set_avrc_rn_playstatus_callback(onPlayStatus);
  a2dp.set_on_volumechange(onVolumeCelular);
  a2dp.set_avrc_metadata_callback(onMetadata);
  // pede ao celular: titulo, artista, album e GENERO (se o app mandar)
  a2dp.set_avrc_metadata_attribute_mask(ESP_AVRC_MD_ATTR_TITLE | ESP_AVRC_MD_ATTR_ARTIST |
                                        ESP_AVRC_MD_ATTR_ALBUM | ESP_AVRC_MD_ATTR_GENRE);
  a2dp.start("MBG Som");
  aplicarVolume(volume);

  Link.println("HELLO DEVKIT");
  Serial.println("MBG Som pronto (processador ativo)");
}

void loop() {
  lerLink();
  if (btMudou)      { btMudou = false;      Link.printf("BT %d\n", btConectado); }
  if (playMudou)    { playMudou = false;    Link.printf("PLAY %d\n", tocando); }
  if (volMudou)     { volMudou = false;     Link.printf("VOL %d\n", volume); }
  if (tituloMudou)  { tituloMudou = false;  enviarTexto("TITLE", titulo); }
  if (artistaMudou) { artistaMudou = false; enviarTexto("ARTIST", artista); }
  if (albumMudou)   { albumMudou = false;   enviarTexto("ALBUM", album); }
  if (generoMudou)  { generoMudou = false;  enviarTexto("GENRE", genero); }

  // clima e batidas pro mascote
  static int climaEnviado = -1, bpmEnviado = -1;
  static uint32_t batidasEnviadas = 0;
  if (tocando && proc.batidas != batidasEnviadas) { batidasEnviadas = proc.batidas; Link.println("BEAT"); }
  if (proc.clima != climaEnviado || abs(proc.bpm - bpmEnviado) > 5) {
    climaEnviado = proc.clima;  bpmEnviado = proc.bpm;
    Link.printf("CLIMA %d %d\n", climaEnviado, bpmEnviado);
  }

  // diagnostico do clima, 1x por segundo
  static unsigned long ultAnl = 0;
  if (tocando && millis() - ultAnl >= 1000) {
    ultAnl = millis();
    Link.printf("ANL bpm=%d graves=%.2f nivel=%.3f clima=%d\n", proc.bpm, proc.dbgGraves, proc.dbgNivel, proc.clima);
  }

  // nivel do som pro mascote do S3 (~15 vezes por segundo)
  static unsigned long ultLvl = 0;
  if (millis() - ultLvl >= 66) {
    ultLvl = millis();
    int s = constrain((int)(proc.picoSub * 100), 0, 100);
    int p = constrain((int)(proc.picoPrin * 100), 0, 100);
    proc.picoSub = 0;  proc.picoPrin = 0;
    if (tocando) Link.printf("LVL %d %d\n", s, p);
  }
  delay(2);
}
