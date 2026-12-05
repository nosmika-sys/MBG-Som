// Efeitos. Cada zona desenha num buffer próprio (s.buf, tamanho L) e depois
// é copiada pra fita aplicando espelhar / inverter / brilho da zona.
#include "shared.h"

// Categorias (aparecem como abas no app)
#define C_BAS "Básicos"
#define C_COR "Cores"
#define C_MOV "Movimento"
#define C_NAT "Natureza"
#define C_SIN "Sinalização"
#define C_MUS "Música"
#define C_PAN "Painel"
#define C_MPN "Música • Painel"
#define C_MBR "Música • Barra"

// A ordem define o número do efeito: novos efeitos entram SEMPRE no fim
// (as cenas salvas guardam o número).
const EffectInfo EFFECTS[] = {
  {"Cor sólida",            false, 1, "—",          "—",                 C_BAS},  // 0
  {"Respirar",              false, 1, "Velocidade", "Brilho mínimo",     C_BAS},  // 1
  {"Arco-íris",             false, 0, "Velocidade", "Tamanho das cores", C_COR},  // 2
  {"Degradê das cores",     false, 3, "Velocidade", "—",                 C_COR},  // 3
  {"Cometa",                false, 1, "Velocidade", "Tamanho do rastro", C_MOV},  // 4
  {"Vai e volta",           false, 1, "Velocidade", "Tamanho do rastro", C_MOV},  // 5
  {"Cintilar",              false, 2, "Velocidade", "Quantidade",        C_NAT},  // 6
  {"Fogo",                  false, 0, "Faíscas",    "Altura da chama",   C_NAT},  // 7
  {"Polícia",               false, 0, "Velocidade", "—",                 C_SIN},  // 8
  {"Estrobo",               false, 2, "Velocidade", "—",                 C_BAS},  // 9
  {"Corrida",               false, 2, "Velocidade", "—",                 C_MOV},  // 10
  {"Ondas de cor",          false, 2, "Velocidade", "Tamanho das ondas", C_COR},  // 11
  {"Confete",               false, 0, "Velocidade", "Quantidade",        C_COR},  // 12
  {"VU do centro",          true,  3, "Queda",      "Sensibilidade",     C_MUS},  // 13
  {"VU barra",              true,  3, "Queda",      "Sensibilidade",     C_MUS},  // 14
  {"Pulso no grave",        true,  2, "Queda",      "Sensibilidade",     C_MUS},  // 15
  {"Espectro",              true,  3, "Suavidade",  "Sensibilidade",     C_MUS},  // 16
  {"Ondas na batida",       true,  2, "Velocidade", "Sensibilidade",     C_MUS},  // 17
  {"Estrobo na batida",     true,  2, "Duração",    "Sensibilidade",     C_MUS},  // 18
  {"Faíscas no som",        true,  3, "Queda",      "Sensibilidade",     C_MUS},  // 19
  {"Cor da música",         true,  0, "Queda",      "Sensibilidade",     C_MUS},  // 20
  {"Cachoeira",             true,  0, "Velocidade", "Sensibilidade",     C_MUS},  // 21
  {"Fogo musical",          true,  0, "Altura",     "Sensibilidade",     C_MUS},  // 22
  {"Graves e agudos",       true,  2, "Queda",      "Sensibilidade",     C_MUS},  // 23
  {"Cometa na batida",      true,  2, "Velocidade", "Rastro",            C_MUS},  // 24
  // ---- novos ----
  {"Scanner (KITT)",        false, 1, "Velocidade", "Tamanho do rastro", C_MOV},  // 25
  {"Meteoro",               false, 1, "Velocidade", "Tamanho",           C_MOV},  // 26
  {"Teatro",                false, 2, "Velocidade", "Espaçamento",       C_MOV},  // 27
  {"Bolinhas quicando",     false, 3, "Velocidade", "Quantidade",        C_MOV},  // 28
  {"Malabares",             false, 0, "Velocidade", "Quantidade",        C_MOV},  // 29
  {"Seta sequencial",       false, 1, "Velocidade", "Pausa",             C_SIN},  // 30
  {"Sirene ambulância",     false, 0, "Velocidade", "—",                 C_SIN},  // 31
  {"Pisca alerta",          false, 1, "Velocidade", "—",                 C_SIN},  // 32
  {"Batimento",             false, 1, "Ritmo",      "—",                 C_BAS},  // 33
  {"Duas cores girando",    false, 2, "Velocidade", "Tamanho",           C_COR},  // 34
  {"Festa",                 false, 0, "Velocidade", "Tamanho das cores", C_COR},  // 35
  {"Aurora",                false, 0, "Velocidade", "Tamanho",           C_NAT},  // 36
  {"Oceano",                false, 0, "Velocidade", "Tamanho",           C_NAT},  // 37
  {"Lava",                  false, 0, "Velocidade", "Tamanho",           C_NAT},  // 38
  {"Estrelas",              false, 1, "Velocidade", "Quantidade",        C_NAT},  // 39
  {"Relâmpago",             false, 1, "Frequência", "Tamanho",           C_NAT},  // 40
  {"Chuva",                 false, 1, "Velocidade", "Quantidade",        C_NAT},  // 41
  {"Ondas do centro",       false, 2, "Velocidade", "Tamanho das ondas", C_MOV},  // 42
  {"Batida do centro",      true,  2, "Queda",      "Sensibilidade",     C_MUS},  // 43
  {"Arco-íris no ritmo",    true,  0, "Velocidade", "Sensibilidade",     C_MUS},  // 44
  {"Respirar no som",       true,  2, "Queda",      "Sensibilidade",     C_MUS},  // 45
  {"Relâmpago na batida",   true,  1, "Duração",    "Sensibilidade",     C_MUS},  // 46
  {"Pontos do espectro",    true,  0, "Queda",      "Sensibilidade",     C_MUS},  // 47
  {"Espectro do centro",    true,  3, "Suavidade",  "Sensibilidade",     C_MUS},  // 48
  {"Medidor duplo",         true,  3, "Queda",      "Sensibilidade",     C_MUS},  // 49
  // ---- painel (matriz): use numa zona marcada como painel ----
  {"Equalizador",           true,  3, "Queda",      "Sensibilidade",     C_MPN},  // 50
  {"VU painel",             true,  3, "Queda",      "Sensibilidade",     C_MPN},  // 51
  {"Ondas na batida 2D",    true,  2, "Velocidade", "Sensibilidade",     C_MPN},  // 52
  {"Pulso do centro",       true,  2, "Queda",      "Sensibilidade",     C_MPN},  // 53
  {"Fogo largo",            false, 0, "Faíscas",    "Altura da chama",   C_PAN},  // 54
  {"Chuva digital",         false, 1, "Velocidade", "Quantidade",        C_PAN},  // 55
  {"Arco-íris diagonal",    false, 0, "Velocidade", "Tamanho das cores", C_PAN},  // 56
  {"Plasma",                false, 0, "Velocidade", "Tamanho",           C_PAN},  // 57
  {"Barras do meio",        true,  3, "Queda",      "Sensibilidade",     C_MPN},  // 58
  {"Cascata do som",        true,  0, "Velocidade", "Sensibilidade",     C_MPN},  // 59
  {"Colunas na batida",     true,  2, "Apagar",     "Sensibilidade",     C_MPN},  // 60
  {"Fogo no som",           true,  0, "Altura",     "Sensibilidade",     C_MPN},  // 61
  {"Equalizador arco-íris", true,  0, "Queda",      "Sensibilidade",     C_MPN},  // 62
  {"Pontos dançando",       true,  2, "Rastro",     "Sensibilidade",     C_MPN},  // 63
  {"Flash na batida",       true,  2, "Queda",      "Sensibilidade",     C_MPN},  // 64
  {"Onda do som",           true,  2, "Velocidade", "Sensibilidade",     C_MPN},  // 65
  {"Quadrados do centro",   true,  3, "Queda",      "Sensibilidade",     C_MPN},  // 66
  {"Chuva no som",          true,  0, "Velocidade", "Sensibilidade",     C_MPN},  // 67
  // ---- VU para barras ----
  {"VU clássico",           true,  0, "Queda",      "Sensibilidade",     C_MBR},  // 68
  {"VU com pico que cai",   true,  3, "Queda",      "Sensibilidade",     C_MBR},  // 69
  {"VU em blocos",          true,  3, "Queda",      "Sensibilidade",     C_MBR},  // 70
  {"VU grave x agudo",      true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 71
  {"VU arco-íris",          true,  0, "Queda",      "Sensibilidade",     C_MBR},  // 72
  {"VU fogo",               true,  0, "Queda",      "Sensibilidade",     C_MBR},  // 73
  {"VU pulsante",           true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 74
  {"VU bolinha quicando",   true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 75
  {"VU suave",              true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 76
  {"VU cometa",             true,  2, "Rastro",     "Sensibilidade",     C_MBR},  // 77
  // ---- barras que respondem aos agudos ----
  {"VU agudos",             true,  3, "Queda",      "Sensibilidade",     C_MBR},  // 78
  {"VU 3 faixas",           true,  3, "Queda",      "Sensibilidade",     C_MBR},  // 79
  {"Faíscas nos agudos",    true,  2, "Apagar",     "Sensibilidade",     C_MBR},  // 80
  {"Flash nos agudos",      true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 81
  {"Cometa nos agudos",     true,  2, "Velocidade", "Sensibilidade",     C_MBR},  // 82
  {"Grave com brilho agudo",true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 83
  {"Agudos do centro",      true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 84
  {"Batida grave e aguda",  true,  2, "Queda",      "Sensibilidade",     C_MBR},  // 85
};
static const uint8_t FIRST_PANEL_FX = 50;
static const uint8_t LAST_PANEL_FX = 67;   // 50..67 são efeitos de grade; do 68 em diante voltam a ser de fita
static inline bool is2D(uint8_t fx) { return fx >= FIRST_PANEL_FX && fx <= LAST_PANEL_FX; }
const uint8_t EFFECT_COUNT = sizeof(EFFECTS) / sizeof(EFFECTS[0]);

struct ZoneState {
  CRGB* buf;
  uint8_t* heat;
  uint16_t len;
  uint32_t lastMs;
  float pos;
  int8_t dir;
  float env;
  float peak;
  float spec[NUM_BANDS];
  uint32_t beatSeen;
  uint32_t hiSeen;
  float ripple[6];
  uint8_t rippleHue[6];
  float comet[4];
  uint32_t frame;
  uint32_t t0;
  float colPeak[64];
  float ballH[4];
  float ballV[4];
  uint32_t ballT[4];
};

DEFINE_GRADIENT_PALETTE(aurora_gp){
  0, 0, 0, 0,  50, 0, 30, 10,  100, 0, 180, 70,  150, 10, 120, 190,  200, 110, 0, 170,  255, 0, 0, 0};
static const CRGBPalette16 auroraPal = aurora_gp;

static ZoneState zs[MAX_ZONES];

void resetZoneState(uint8_t zi) {
  ZoneState& s = zs[zi];
  if (s.buf) memset((void*)s.buf, 0, sizeof(CRGB) * s.len);
  if (s.heat) memset(s.heat, 0, s.len);
  s.pos = 0;
  s.dir = 1;
  s.env = 0;
  s.peak = 0;
  for (int i = 0; i < NUM_BANDS; i++) s.spec[i] = 0;
  for (int i = 0; i < 6; i++) s.ripple[i] = -1;
  for (int i = 0; i < 4; i++) s.comet[i] = -1;
  s.beatSeen = audioData.beatCount;
  s.hiSeen = audioData.hiBeatCount;
  s.frame = 0;
  s.t0 = 0;
  for (int i = 0; i < 4; i++) { s.ballH[i] = 0; s.ballV[i] = 0; s.ballT[i] = 0; }
  for (int i = 0; i < 64; i++) s.colPeak[i] = 0;
}

static bool ensureBuf(uint8_t zi, uint16_t L) {
  ZoneState& s = zs[zi];
  if (s.buf && s.len == L) return true;
  free(s.buf);
  free(s.heat);
  s.buf = (CRGB*)calloc(L, sizeof(CRGB));
  s.heat = (uint8_t*)calloc(L, 1);
  s.len = (s.buf && s.heat) ? L : 0;
  resetZoneState(zi);
  return s.len == L;
}

static inline CRGB blend3(const CRGB* c, uint8_t pos) {
  if (pos < 128) return blend(c[0], c[1], pos * 2);
  return blend(c[1], c[2], (pos - 128) * 2);
}

static inline CRGB scaled(CRGB c, uint8_t v) {
  c.nscale8_video(v);
  return c;
}

static inline float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

// envelope com queda controlada pela "velocidade"
static inline float follow(float env, float target, uint8_t sx) {
  float decay = 0.80f + (sx / 255.0f) * 0.18f;
  float d = env * decay;
  return target > d ? target : d;
}

static bool newHiBeat(ZoneState& s) {   // batida dos agudos (chimbal, prato)
  if (audioData.hiBeatCount != s.hiSeen) {
    s.hiSeen = audioData.hiBeatCount;
    return true;
  }
  return false;
}

static bool newBeat(ZoneState& s) {
  if (audioData.beatCount != s.beatSeen) {
    s.beatSeen = audioData.beatCount;
    return true;
  }
  return false;
}

// ---------- "minhas cores": troca as cores fixas dos efeitos pelas cores da zona ----------
static bool MC = false;
static CRGBPalette16 userPal;   // cor1 -> cor2 -> cor3 -> cor1 (dá a volta, como o arco-íris)
static CRGBPalette16 userHeat;  // preto -> cor1 -> cor2 -> cor3 (no lugar do fogo)

static void setupColors(const Zone& z) {
  MC = z.mc;
  if (MC) {
    userPal = CRGBPalette16(z.col[0], z.col[1], z.col[2], z.col[0]);
    userHeat = CRGBPalette16(CRGB::Black, z.col[0], z.col[1], z.col[2]);
  }
}
static inline CRGB hueCol(uint8_t h, uint8_t sat = 255, uint8_t val = 255) {
  if (MC) return ColorFromPalette(userPal, h, val, LINEARBLEND);
  return CHSV(h, sat, val);
}
static inline CRGB heatCol(uint8_t t) {
  if (MC) return ColorFromPalette(userHeat, scale8(t, 240), 255, LINEARBLEND);
  return HeatColor(t);
}
static void rainbowFill(CRGB* b, uint16_t L, uint8_t hue, uint8_t delta) {
  if (!MC) { fill_rainbow(b, L, hue, delta); return; }
  for (uint16_t i = 0; i < L; i++) b[i] = ColorFromPalette(userPal, (uint8_t)(hue + i * delta), 255, LINEARBLEND);
}
static inline CRGB fixedCol(const Zone& z, uint8_t slot, CRGB def) { return MC ? z.col[slot] : def; }

static void fire(ZoneState& s, uint16_t L, uint8_t cooling, uint8_t sparking) {
  uint8_t* heat = s.heat;
  for (uint16_t i = 0; i < L; i++) heat[i] = qsub8(heat[i], random8(0, ((cooling * 10) / L) + 2));
  for (int k = L - 1; k >= 2; k--) heat[k] = (heat[k - 1] + heat[k - 2] + heat[k - 2]) / 3;
  if (random8() < sparking) {
    int y = random8(min<int>(7, L));
    heat[y] = qadd8(heat[y], random8(160, 255));
  }
  for (uint16_t j = 0; j < L; j++) s.buf[j] = heatCol(heat[j]);
}

static void draw(uint8_t zi, uint16_t L) {
  Zone& z = zones[zi];
  ZoneState& s = zs[zi];
  CRGB* b = s.buf;
  uint32_t now = millis();
  float dt = (now - s.lastMs) / 1000.0f;
  if (dt > 0.2f) dt = 0.2f;
  s.lastMs = now;
  s.frame++;
  const float sens = z.ix / 128.0f;
  setupColors(z);

  switch (z.fx) {
    case 0:  // Cor sólida
      fill_solid(b, L, z.col[0]);
      break;

    case 1: {  // Respirar
      uint8_t v = beatsin8(4 + z.sx / 8, z.ix / 2, 255);
      fill_solid(b, L, scaled(z.col[0], v));
      break;
    }

    case 2: {  // Arco-íris
      uint8_t hue = (uint8_t)((now * (uint32_t)(z.sx + 1)) >> 11);
      rainbowFill(b, L, hue, 1 + z.ix / 16);
      break;
    }

    case 3: {  // Degradê das cores
      uint32_t off = (now * (uint32_t)(z.sx + 1)) >> 10;
      for (uint16_t i = 0; i < L; i++) {
        uint8_t p = (uint8_t)(i * 255 / max<uint16_t>(1, L) + off);
        uint8_t tri = p < 128 ? p * 2 : (255 - p) * 2;
        b[i] = blend3(z.col, tri);
      }
      break;
    }

    case 4:    // Cometa
    case 5: {  // Vai e volta
      fadeToBlackBy(b, L, map(z.ix, 0, 255, 120, 6));
      float spd = 5 + z.sx * 0.6f;
      if (z.fx == 4) {
        s.pos += spd * dt;
        while (s.pos >= L) s.pos -= L;
      } else {
        s.pos += s.dir * spd * dt;
        if (s.pos >= L - 1) { s.pos = L - 1; s.dir = -1; }
        if (s.pos <= 0) { s.pos = 0; s.dir = 1; }
      }
      b[(uint16_t)s.pos % L] = z.col[0];
      break;
    }

    case 6: {  // Cintilar
      fadeToBlackBy(b, L, 6 + z.sx / 12);
      uint8_t spawn = 1 + L / 60;
      for (uint8_t k = 0; k < spawn; k++)
        if (random8() < 6 + z.ix / 3) b[random16(L)] = z.col[random8(2)];
      break;
    }

    case 7:  // Fogo
      fire(s, L, 90 - z.ix / 4, 50 + z.sx / 2);
      break;

    case 8: {  // Polícia
      uint8_t phase = (now / (40 + (255 - z.sx) * 2)) % 8;
      fill_solid(b, L, CRGB::Black);
      uint16_t half = L / 2;
      if (phase == 0 || phase == 2) fill_solid(b, half, fixedCol(z, 0, CRGB::Red));
      if (phase == 4 || phase == 6) fill_solid(b + half, L - half, fixedCol(z, 1, CRGB::Blue));
      break;
    }

    case 9: {  // Estrobo
      uint32_t period = 40 + (255 - z.sx) * 4;
      fill_solid(b, L, (now % period) < 25 ? z.col[0] : z.col[1]);
      break;
    }

    case 10: {  // Corrida
      uint32_t off = now / (15 + (255 - z.sx));
      for (uint16_t i = 0; i < L; i++) b[i] = ((i + off) % 3 == 0) ? z.col[0] : z.col[1];
      break;
    }

    case 11: {  // Ondas de cor
      for (uint16_t i = 0; i < L; i++) {
        uint8_t v = sin8(i * (4 + z.ix / 8) + (now * (z.sx + 1)) / 64);
        b[i] = blend(z.col[0], z.col[1], v);
      }
      break;
    }

    case 12: {  // Confete
      fadeToBlackBy(b, L, 8 + z.sx / 10);
      uint8_t spawn = 1 + L / 80;
      for (uint8_t k = 0; k < spawn; k++)
        if (random8() < 40 + z.ix / 2) b[random16(L)] += hueCol(random8(), 200, 255);
      break;
    }

    // ---------------- música ----------------

    case 13:    // VU do centro
    case 14: {  // VU barra
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      s.peak = fmaxf(s.env, s.peak - 0.4f * dt);
      fill_solid(b, L, CRGB::Black);
      if (z.fx == 13) {
        float c = L / 2.0f;
        for (uint16_t i = 0; i < L; i++) {
          float d = fabsf(i + 0.5f - c) / c;
          if (d <= s.env) b[i] = blend3(z.col, (uint8_t)(d * 255));
        }
        int p = (int)(s.peak * c);
        int a = (int)c - p - 1, bb = (int)c + p;
        if (s.peak > 0.02f) {
          if (a >= 0 && a < L) b[a] = CRGB::White;
          if (bb >= 0 && bb < L) b[bb] = CRGB::White;
        }
      } else {
        uint16_t n = (uint16_t)(s.env * L);
        for (uint16_t i = 0; i < n && i < L; i++) b[i] = blend3(z.col, i * 255 / max<uint16_t>(1, L));
        int p = (int)(s.peak * L);
        if (s.peak > 0.02f && p < L) b[p] = CRGB::White;
      }
      break;
    }

    case 15: {  // Pulso no grave
      float lvl = clamp01(audioData.bass * sens);
      if (newBeat(s)) lvl = 1.0f;
      s.env = follow(s.env, lvl, z.sx);
      CRGB c = blend(z.col[0], z.col[1], (uint8_t)(s.env * 255));
      fill_solid(b, L, scaled(c, (uint8_t)(s.env * 255)));
      break;
    }

    case 16: {  // Espectro
      float smooth = 0.3f + (z.sx / 255.0f) * 0.65f;
      for (int k = 0; k < NUM_BANDS; k++) {
        float v = clamp01(audioData.bands[k] * sens);
        s.spec[k] = v > s.spec[k] ? v : s.spec[k] * smooth;
      }
      for (uint16_t i = 0; i < L; i++) {
        uint8_t band = (uint32_t)i * NUM_BANDS / L;
        b[i] = scaled(blend3(z.col, band * 255 / (NUM_BANDS - 1)), (uint8_t)(s.spec[band] * 255));
      }
      break;
    }

    case 17: {  // Ondas na batida
      fadeToBlackBy(b, L, 45);
      if (newBeat(s) && audioData.bass * sens > 0.15f) {
        for (int k = 0; k < 6; k++)
          if (s.ripple[k] < 0) {
            s.ripple[k] = 0;
            s.rippleHue[k] = random8();
            break;
          }
      }
      float spd = 10 + z.sx * 0.5f;
      float c = L / 2.0f;
      for (int k = 0; k < 6; k++) {
        if (s.ripple[k] < 0) continue;
        s.ripple[k] += spd * dt;
        if (s.ripple[k] > c) { s.ripple[k] = -1; continue; }
        uint8_t fade = 255 - (uint8_t)(s.ripple[k] / c * 255);
        CRGB col = (k % 2 == 0) ? z.col[0] : z.col[1];
        col.nscale8_video(fade);
        int a = (int)(c - s.ripple[k]), bb = (int)(c + s.ripple[k]);
        if (a >= 0 && a < L) b[a] += col;
        if (bb >= 0 && bb < L) b[bb] += col;
      }
      break;
    }

    case 18: {  // Estrobo na batida
      if (newBeat(s) && audioData.bass * sens > 0.12f) s.t0 = now;
      uint32_t dur = 20 + z.sx / 3;
      fill_solid(b, L, (now - s.t0) < dur ? z.col[0] : z.col[1]);
      break;
    }

    case 19: {  // Faíscas no som
      fadeToBlackBy(b, L, 20 + (255 - z.sx) / 6);
      float lvl = clamp01(audioData.vol * sens);
      uint16_t n = (uint16_t)(lvl * lvl * L / 6);
      for (uint16_t k = 0; k < n; k++) b[random16(L)] = z.col[random8(3)];
      break;
    }

    case 20: {  // Cor da música
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, hueCol(audioData.domBand * 15, 255, (uint8_t)(s.env * 255)));
      break;
    }

    case 21: {  // Cachoeira
      uint8_t every = 1 + (255 - z.sx) / 40;
      if (s.frame % every == 0) {
        for (int i = L - 1; i > 0; i--) b[i] = b[i - 1];
        float lvl = clamp01(audioData.vol * sens);
        b[0] = hueCol(audioData.domBand * 15, 255, (uint8_t)(lvl * 255));
      }
      break;
    }

    case 22: {  // Fogo musical
      float lvl = clamp01(audioData.vol * sens);
      fire(s, L, 100 - z.sx / 4, (uint8_t)(lvl * 255));
      break;
    }

    case 23: {  // Graves e agudos
      float bass = clamp01(audioData.bass * sens);
      float tre = clamp01(audioData.treble * sens * 1.5f);
      s.env = follow(s.env, bass, z.sx);
      s.peak = follow(s.peak, tre, z.sx);
      fill_solid(b, L, CRGB::Black);
      uint16_t half = L / 2;
      uint16_t nb = (uint16_t)(s.env * half), nt = (uint16_t)(s.peak * (L - half));
      for (uint16_t i = 0; i < nb; i++) b[i] = z.col[0];
      for (uint16_t i = 0; i < nt; i++) b[L - 1 - i] = z.col[1];
      break;
    }

    case 24: {  // Cometa na batida
      fadeToBlackBy(b, L, map(z.ix, 0, 255, 110, 10));
      if (newBeat(s)) {
        for (int k = 0; k < 4; k++)
          if (s.comet[k] < 0) { s.comet[k] = 0; break; }
      }
      float spd = 20 + z.sx * 0.8f;
      for (int k = 0; k < 4; k++) {
        if (s.comet[k] < 0) continue;
        s.comet[k] += spd * dt;
        if (s.comet[k] >= L) { s.comet[k] = -1; continue; }
        b[(uint16_t)s.comet[k]] = (k % 2 == 0) ? z.col[0] : z.col[1];
      }
      break;
    }

    // ---------------- novos normais ----------------

    case 25: {  // Scanner (KITT)
      fadeToBlackBy(b, L, map(z.ix, 0, 255, 160, 18));
      float spd = 10 + z.sx * 0.8f;
      s.pos += s.dir * spd * dt;
      if (s.pos >= L - 1) { s.pos = L - 1; s.dir = -1; }
      if (s.pos <= 0) { s.pos = 0; s.dir = 1; }
      int p = (int)s.pos;
      for (int k = -1; k <= 1; k++) if (p + k >= 0 && p + k < L) b[p + k] = k ? scaled(z.col[0], 140) : z.col[0];
      break;
    }

    case 26: {  // Meteoro
      for (uint16_t i = 0; i < L; i++) if (random8() > 80) b[i].fadeToBlackBy(40 + (255 - z.sx) / 8);
      float spd = 8 + z.sx * 0.7f;
      s.pos += spd * dt;
      if (s.pos >= L + 10) s.pos = 0;
      uint8_t sz = 1 + z.ix / 40;
      for (uint8_t k = 0; k < sz; k++) { int p = (int)s.pos - k; if (p >= 0 && p < L) b[p] = z.col[0]; }
      break;
    }

    case 27: {  // Teatro
      uint32_t off = now / (20 + (255 - z.sx));
      uint8_t sp = 3 + z.ix / 50;
      for (uint16_t i = 0; i < L; i++) b[i] = ((i + off) % sp == 0) ? z.col[0] : z.col[1];
      break;
    }

    case 28: {  // Bolinhas quicando
      const float G = -9.81f;
      uint8_t n = 1 + z.ix / 64;
      float tscale = 0.4f + z.sx / 255.0f * 1.6f;
      fill_solid(b, L, CRGB::Black);
      for (uint8_t k = 0; k < n; k++) {
        if (s.ballV[k] == 0) { s.ballV[k] = sqrtf(-2 * G) * (1.0f - k * 0.07f); s.ballT[k] = now; }
        float tc = (now - s.ballT[k]) / 1000.0f * tscale;
        float h = 0.5f * G * tc * tc + s.ballV[k] * tc;
        if (h < 0) {
          h = 0; s.ballT[k] = now;
          s.ballV[k] *= 0.90f - k * 0.02f;
          if (s.ballV[k] < 0.6f) s.ballV[k] = sqrtf(-2 * G) * (1.0f - k * 0.07f);
        }
        int p = (int)(clamp01(h) * (L - 1));
        b[p] = z.col[k % 3];
      }
      break;
    }

    case 29: {  // Malabares
      fadeToBlackBy(b, L, 20);
      uint8_t n = 2 + z.ix / 40, hue = 0;
      for (uint8_t k = 0; k < n; k++) {
        b[beatsin16(k + 3 + z.sx / 24, 0, L - 1)] |= hueCol(hue, 220, 255);
        hue += 256 / n;
      }
      break;
    }

    case 30: {  // Seta sequencial
      uint32_t fillMs = 150 + (255 - z.sx) * 3, holdMs = 200, offMs = 120 + z.ix * 3;
      uint32_t t = now % (fillMs + holdMs + offMs);
      fill_solid(b, L, CRGB::Black);
      if (t < fillMs) { uint16_t n = (uint32_t)L * t / fillMs; for (uint16_t i = 0; i < n; i++) b[i] = z.col[0]; }
      else if (t < fillMs + holdMs) fill_solid(b, L, z.col[0]);
      break;
    }

    case 31: {  // Sirene ambulância
      uint32_t per = 50 + (255 - z.sx) * 2;
      uint8_t ph = (now / per) % 4;
      bool side = (now / (per * 4)) % 2;
      fill_solid(b, L, CRGB::Black);
      uint16_t half = L / 2;
      if (ph == 0 || ph == 2) {
        if (side) fill_solid(b, half, fixedCol(z, 0, CRGB::Red));
        else fill_solid(b + half, L - half, fixedCol(z, 1, CRGB::White));
      }
      break;
    }

    case 32: {  // Pisca alerta
      uint32_t per = 300 + (255 - z.sx) * 3;
      fill_solid(b, L, (now % (per * 2)) < per ? z.col[0] : CRGB::Black);
      break;
    }

    case 33: {  // Batimento
      uint32_t per = 60000UL / (40 + z.sx / 2);
      uint32_t t = now % per;
      float v = 0;
      if (t < 140) v = 1.0f - fabsf((float)t - 70) / 70.0f;
      else if (t >= 220 && t < 360) v = 0.75f * (1.0f - fabsf((float)t - 290) / 70.0f);
      fill_solid(b, L, scaled(z.col[0], (uint8_t)(v * 255)));
      break;
    }

    case 34: {  // Duas cores girando
      uint32_t off = (now * (uint32_t)(z.sx + 1)) >> 9;
      uint16_t w = 4 + z.ix / 6;
      for (uint16_t i = 0; i < L; i++) b[i] = blend(z.col[0], z.col[1], sin8((uint8_t)((i * 128) / w + off)));
      break;
    }

    case 35: {  // Festa
      uint8_t off = (uint8_t)((now * (uint32_t)(z.sx + 1)) >> 10);
      for (uint16_t i = 0; i < L; i++) b[i] = ColorFromPalette(MC ? userPal : CRGBPalette16(PartyColors_p), (uint8_t)(i * (1 + z.ix / 24) + off), 255, LINEARBLEND);
      break;
    }

    case 36:    // Aurora
    case 37:    // Oceano
    case 38: {  // Lava
      CRGBPalette16 pal = MC ? userPal : z.fx == 36 ? auroraPal : (z.fx == 37 ? CRGBPalette16(OceanColors_p) : CRGBPalette16(LavaColors_p));
      uint16_t scale = 8 + z.ix / 3;
      uint32_t t = (now * (uint32_t)(z.sx + 8)) >> 6;
      for (uint16_t i = 0; i < L; i++) {
        uint8_t n = inoise8(i * scale, t);
        uint8_t v = z.fx == 36 ? qadd8(inoise8(i * scale / 2 + 5000, t / 2), 40) : 255;
        b[i] = ColorFromPalette(pal, n, v, LINEARBLEND);
      }
      break;
    }

    case 39: {  // Estrelas (acendem e apagam devagar)
      uint8_t inc = 1 + z.sx / 32;
      for (uint16_t i = 0; i < L; i++) {
        uint8_t &h = s.heat[i];
        if (h == 0) { if (random16(4000) < 4 + z.ix / 4) h = 1; }
        else h = (h + inc > 255) ? 0 : h + inc;
        uint8_t v = h < 128 ? h * 2 : (255 - h) * 2;
        b[i] = scaled(z.col[0], v);
      }
      break;
    }

    case 40: {  // Relâmpago
      fadeToBlackBy(b, L, 90);
      if (now >= s.t0) {
        if (s.dir <= 0) {   // nova sequência de clarões
          s.dir = 2 + random8(3);
          uint16_t len = max<uint16_t>(1, L / 8 + (uint32_t)L * z.ix / 300);
          s.comet[0] = random16(L); s.comet[1] = len;
        }
        uint16_t a = (uint16_t)s.comet[0], len = (uint16_t)s.comet[1];
        for (uint16_t k = 0; k < len; k++) b[(a + k) % L] = scaled(z.col[0], random8(150, 255));
        s.dir--;
        s.t0 = now + (s.dir > 0 ? 40 + random8(90) : 400 + random16(200 + (255 - z.sx) * 30));
      }
      break;
    }

    case 41: {  // Chuva
      uint8_t every = 1 + (255 - z.sx) / 45;
      if (s.frame % every == 0) {
        for (uint16_t i = 0; i + 1 < L; i++) b[i] = b[i + 1];
        b[L - 1] = (random8() < 10 + z.ix / 3) ? z.col[0] : scaled(b[L - 1], 60);
      }
      break;
    }

    case 42: {  // Ondas do centro
      float c = L / 2.0f;
      for (uint16_t i = 0; i < L; i++) {
        float d = fabsf(i + 0.5f - c);
        uint8_t v = sin8((uint8_t)(d * (4 + z.ix / 12)) - (uint8_t)((now * (uint32_t)(z.sx + 1)) >> 6));
        b[i] = scaled(blend(z.col[0], z.col[1], (uint8_t)(d / c * 255)), v);
      }
      break;
    }

    // ---------------- novos de música ----------------

    case 43: {  // Batida do centro
      float lvl = clamp01(audioData.bass * sens);
      if (newBeat(s)) lvl = 1.0f;
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      float c = L / 2.0f, w = s.env * c;
      for (uint16_t i = 0; i < L; i++) {
        float d = fabsf(i + 0.5f - c);
        if (d <= w) b[i] = blend(z.col[0], z.col[1], (uint8_t)(d / c * 255));
      }
      break;
    }

    case 44: {  // Arco-íris no ritmo
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, 200);
      s.pos += (5 + s.env * (30 + z.sx)) * dt;
      rainbowFill(b, L, (uint8_t)s.pos, 3);
      nscale8_video(b, L, 30 + (uint8_t)(s.env * 225));
      break;
    }

    case 45: {  // Respirar no som
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, scaled(blend(z.col[0], z.col[1], (uint8_t)(s.env * 255)), (uint8_t)(s.env * 255)));
      break;
    }

    case 46: {  // Relâmpago na batida
      fadeToBlackBy(b, L, 30 + (255 - z.sx) / 4);
      if (newBeat(s) && audioData.bass * sens > 0.12f) {
        uint16_t len = max<uint16_t>(1, L / 6 + random16(L / 4 + 1)), a = random16(L);
        for (uint16_t k = 0; k < len; k++) b[(a + k) % L] = z.col[0];
      }
      break;
    }

    case 47: {  // Pontos do espectro
      fadeToBlackBy(b, L, 20 + (255 - z.sx) / 8);
      float lvl = clamp01(audioData.vol * sens);
      uint16_t n = (uint16_t)(lvl * lvl * L / 8);
      for (uint16_t k = 0; k < n; k++) b[random16(L)] = hueCol(audioData.domBand * 15 + random8(30), 255, 255);
      break;
    }

    case 48: {  // Espectro do centro (grave no meio, agudo nas pontas)
      float smooth = 0.3f + (z.sx / 255.0f) * 0.65f;
      for (int k = 0; k < NUM_BANDS; k++) {
        float v = clamp01(audioData.bands[k] * sens);
        s.spec[k] = v > s.spec[k] ? v : s.spec[k] * smooth;
      }
      float c = L / 2.0f;
      for (uint16_t i = 0; i < L; i++) {
        uint8_t band = (uint8_t)min<int>(NUM_BANDS - 1, (int)(fabsf(i + 0.5f - c) / c * NUM_BANDS));
        b[i] = scaled(blend3(z.col, band * 255 / (NUM_BANDS - 1)), (uint8_t)(s.spec[band] * 255));
      }
      break;
    }

    case 49: {  // Medidor duplo (sobe das pontas pro meio)
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      uint16_t half = L / 2, n = (uint16_t)(s.env * half);
      for (uint16_t i = 0; i < n; i++) {
        CRGB c = blend3(z.col, i * 255 / max<uint16_t>(1, half));
        b[i] = c; b[L - 1 - i] = c;
      }
      break;
    }

    // ================= VU para barras =================
    case 68: {  // VU clássico: verde, amarelo e vermelho com pico
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      if (s.env >= s.peak) { s.peak = s.env; s.t0 = now; }
      else if (now - s.t0 > 600) s.peak = fmaxf(0, s.peak - 0.5f * dt);
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      for (uint16_t i = 0; i < n && i < L; i++) {
        float f = (float)i / L;
        CRGB c;
        if (MC) c = z.col[f < 0.6f ? 0 : (f < 0.85f ? 1 : 2)];
        else c = f < 0.6f ? CRGB(0, 255, 0) : (f < 0.85f ? CRGB(255, 180, 0) : CRGB(255, 0, 0));
        b[i] = c;
      }
      int p = (int)(s.peak * (L - 1) + 0.5f);
      if (s.peak > 0.03f && p < L) b[p] = CRGB::White;
      break;
    }

    case 69: {  // VU com pico que cai com gravidade
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      if (s.env >= s.ballH[0]) { s.ballH[0] = s.env; s.ballV[0] = 0; }
      else { s.ballV[0] += 1.6f * dt; s.ballH[0] = fmaxf(0, s.ballH[0] - s.ballV[0] * dt); }
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = blend3(z.col, i * 255 / max<uint16_t>(1, L - 1));
      int p = (int)(s.ballH[0] * (L - 1) + 0.5f);
      if (s.ballH[0] > 0.03f && p < L) b[p] = z.col[2];
      break;
    }

    case 70: {  // VU em blocos: segmentos com espaço, igual medidor antigo
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      uint8_t seg = L >= 40 ? 4 : (L >= 16 ? 3 : 2);   // LEDs por bloco (o último fica apagado = espaço)
      uint16_t nSeg = L / seg, on = (uint16_t)(s.env * nSeg + 0.5f);
      for (uint16_t k = 0; k < on && k < nSeg; k++) {
        CRGB c = blend3(z.col, k * 255 / max<uint16_t>(1, nSeg - 1));
        for (uint8_t j = 0; j + 1 < seg; j++) b[k * seg + j] = c;
      }
      break;
    }

    case 71: {  // VU grave x agudo: do meio, um lado é o grave e o outro o agudo
      float bl = clamp01(audioData.bass * sens), tl = clamp01(audioData.treble * sens * 1.6f);
      s.env = follow(s.env, bl, z.sx);
      s.peak = follow(s.peak, tl, z.sx);
      fill_solid(b, L, CRGB::Black);
      uint16_t half = L / 2;
      uint16_t nb = (uint16_t)(s.env * half + 0.5f), nt = (uint16_t)(s.peak * (L - half) + 0.5f);
      for (uint16_t i = 0; i < nb && i < half; i++) b[half - 1 - i] = scaled(z.col[0], 255 - i * 120 / max<uint16_t>(1, half));
      for (uint16_t i = 0; i < nt && half + i < L; i++) b[half + i] = scaled(z.col[1], 255 - i * 120 / max<uint16_t>(1, L - half));
      break;
    }

    case 72: {  // VU arco-íris
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      s.peak = fmaxf(s.env, s.peak - 0.4f * dt);
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = hueCol((uint8_t)(i * 200 / max<uint16_t>(1, L)));
      int p = (int)(s.peak * (L - 1) + 0.5f);
      if (s.peak > 0.03f && p < L) b[p] = CRGB::White;
      break;
    }

    case 73: {  // VU fogo: a barra sobe com cor de fogo e tremula
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      float top = s.env * L;
      for (uint16_t i = 0; i < L && i < top + 1; i++) {
        float f = top > 0 ? i / top : 0;               // 0 na base, 1 no topo
        uint8_t h = 255 - (uint8_t)(f * 170);
        h = qsub8(h, random8(0, 40));
        if (i > top) h = scale8(h, (uint8_t)((top - (i - 1)) * 255));
        b[i] = heatCol(h);
      }
      break;
    }

    case 74: {  // VU pulsante: a barra pisca forte na batida
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      if (newBeat(s)) s.peak = 1.0f;
      else s.peak *= 0.88f;
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      uint8_t bri = 110 + (uint8_t)(s.peak * 145);
      CRGB c = blend(z.col[0], z.col[1], (uint8_t)(s.peak * 255));
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = scaled(c, bri);
      break;
    }

    case 75: {  // VU bolinha quicando: a barra joga uma bolinha pra cima
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      if (s.ballH[0] <= s.env) { s.ballH[0] = s.env; s.ballV[0] = fmaxf(s.ballV[0], 0); }
      if (newBeat(s) && s.env > 0.15f) s.ballV[0] = 0.8f + s.env;          // chute na batida
      s.ballV[0] -= 2.5f * dt;
      s.ballH[0] += s.ballV[0] * dt;
      if (s.ballH[0] > 1) { s.ballH[0] = 1; s.ballV[0] = 0; }
      if (s.ballH[0] < s.env) { s.ballH[0] = s.env; s.ballV[0] = 0; }
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = scaled(z.col[0], 120 + i * 135 / max<uint16_t>(1, L));
      int p = (int)(s.ballH[0] * (L - 1) + 0.5f);
      if (p < L && s.ballH[0] > 0.02f) b[p] = z.col[1];
      break;
    }

    case 76: {  // VU suave: ponta da barra com degradê, sem degraus
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      float top = s.env * L;
      for (uint16_t i = 0; i < L; i++) {
        CRGB c = blend(z.col[0], z.col[1], (uint8_t)(i * 255 / max<uint16_t>(1, L - 1)));
        float a = top - i;                              // >1 aceso, 0..1 ponta, <0 apagado
        if (a >= 1) b[i] = c;
        else if (a > 0) b[i] = scaled(c, (uint8_t)(a * 255));
        else b[i] = CRGB::Black;
      }
      break;
    }

    case 77: {  // VU cometa: a cabeça vai até o nível do som e deixa rastro
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, 120);
      fadeToBlackBy(b, L, 40 + (255 - z.sx) / 3);
      int p = (int)(s.env * (L - 1) + 0.5f);
      if (p < L && s.env > 0.02f) {
        b[p] = z.col[1];
        if (p > 0) b[p - 1] = blend(b[p - 1], z.col[0], 160);
      }
      break;
    }

    // ================= barras que respondem aos agudos =================
    case 78: {  // VU agudos: a barra sobe com os agudos
      float lvl = clamp01(audioData.treble * sens);
      s.env = follow(s.env, lvl, z.sx);
      s.peak = fmaxf(s.env, s.peak - 0.5f * dt);
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = blend3(z.col, i * 255 / max<uint16_t>(1, L - 1));
      int p = (int)(s.peak * (L - 1) + 0.5f);
      if (s.peak > 0.03f && p < L) b[p] = CRGB::White;
      break;
    }

    case 79: {  // VU 3 faixas: embaixo o grave, no meio os médios, em cima os agudos
      float lv[3] = {clamp01(audioData.bass * sens), clamp01(audioData.mid * sens), clamp01(audioData.treble * sens)};
      float* e[3] = {&s.env, &s.peak, &s.pos};
      fill_solid(b, L, CRGB::Black);
      uint16_t part = L / 3;
      for (int k = 0; k < 3; k++) {
        *e[k] = follow(*e[k], lv[k], z.sx);
        uint16_t start = k * part, len = (k == 2) ? (L - 2 * part) : part;
        uint16_t n = (uint16_t)(*e[k] * len + 0.5f);
        for (uint16_t i = 0; i < n && i < len; i++) b[start + i] = scaled(z.col[k], 140 + i * 115 / max<uint16_t>(1, len));
      }
      break;
    }

    case 80: {  // Faíscas nos agudos: cada chimbal solta faíscas, o grave dá um brilho de fundo
      fadeToBlackBy(b, L, 30 + z.sx / 3);
      float bl = clamp01(audioData.bass * sens);
      CRGB bg = scaled(z.col[1], (uint8_t)(bl * 60));
      for (uint16_t i = 0; i < L; i++) b[i] |= bg;
      float tl = clamp01(audioData.treble * sens);
      uint16_t n = (uint16_t)(tl * tl * L / 5);
      if (newHiBeat(s)) n += 2 + L / 12;
      for (uint16_t k = 0; k < n; k++) b[random16(L)] = z.col[0];
      break;
    }

    case 81: {  // Flash nos agudos: a barra pisca a cada chimbal
      if (newHiBeat(s)) s.env = 1.0f;
      else s.env *= 0.70f + (z.sx / 255.0f) * 0.25f;
      CRGB c = blend(z.col[1], z.col[0], (uint8_t)(s.env * 255));
      fill_solid(b, L, scaled(c, (uint8_t)(s.env * 255)));
      break;
    }

    case 82: {  // Cometa nos agudos: cada chimbal dispara um cometa barra acima
      fadeToBlackBy(b, L, 70);
      if (newHiBeat(s)) {
        for (int k = 0; k < 6; k++) if (s.ripple[k] < 0) { s.ripple[k] = 0; break; }
      }
      float spd = (0.6f + z.sx / 128.0f) * L;     // LEDs por segundo
      for (int k = 0; k < 6; k++) {
        if (s.ripple[k] < 0) continue;
        s.ripple[k] += spd * dt;
        int p = (int)s.ripple[k];
        if (p >= L) { s.ripple[k] = -1; continue; }
        b[p] = z.col[k & 1];
      }
      break;
    }

    case 83: {  // Grave com brilho agudo: a altura é o grave, os agudos clareiam a barra
      float bl = clamp01(audioData.bass * sens), tl = clamp01(audioData.treble * sens);
      s.env = follow(s.env, bl, z.sx);
      s.peak = follow(s.peak, tl, 60);
      fill_solid(b, L, CRGB::Black);
      uint16_t n = (uint16_t)(s.env * L + 0.5f);
      CRGB c = blend(z.col[0], z.col[1], (uint8_t)(s.peak * 255));
      uint8_t w = (uint8_t)(s.peak * 80);
      c += CRGB(w, w, w);
      for (uint16_t i = 0; i < n && i < L; i++) b[i] = c;
      break;
    }

    case 84: {  // Agudos do centro: abre do meio pras pontas com os agudos
      float lvl = clamp01(audioData.treble * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      float c = L / 2.0f;
      for (uint16_t i = 0; i < L; i++) {
        float d = fabsf(i + 0.5f - c) / c;
        if (d <= s.env) b[i] = blend(z.col[0], z.col[1], (uint8_t)(d * 255));
      }
      break;
    }

    case 85: {  // Batida grave e aguda: grave acende a metade de baixo, agudo a de cima
      if (newBeat(s)) s.env = 1.0f; else s.env *= 0.82f + (z.sx / 255.0f) * 0.15f;
      if (newHiBeat(s)) s.peak = 1.0f; else s.peak *= 0.75f + (z.sx / 255.0f) * 0.2f;
      uint16_t half = L / 2;
      fill_solid(b, half, scaled(z.col[0], (uint8_t)(s.env * 255)));
      fill_solid(b + half, L - half, scaled(z.col[1], (uint8_t)(s.peak * 255)));
      break;
    }

    default:
      fill_solid(b, L, CRGB::Black);
  }
}

// ---------------- painel (matriz) ----------------
// buffer lógico em colunas: índice = x * H + y  (y = 0 é a base da coluna)
static void draw2D(uint8_t zi, uint16_t W, uint16_t H) {
  Zone& z = zones[zi];
  ZoneState& s = zs[zi];
  CRGB* b = s.buf;
  const uint16_t L = W * H;
  uint32_t now = millis();
  float dt = (now - s.lastMs) / 1000.0f;
  if (dt > 0.2f) dt = 0.2f;
  s.lastMs = now;
  s.frame++;
  const float sens = z.ix / 128.0f;
  setupColors(z);
  auto XY = [&](int x, int y) -> CRGB& { return b[x * H + y]; };
  const float cx = (W - 1) / 2.0f, cy = (H - 1) / 2.0f;
  // espectro suavizado e nível de cada coluna (cada coluna pega um grupo de faixas de frequência)
  auto updSpec = [&](float fall) {
    for (int k = 0; k < NUM_BANDS; k++) {
      float v = clamp01(audioData.bands[k] * sens);
      s.spec[k] = v > s.spec[k] ? v : s.spec[k] * fall;
    }
  };
  auto colLvl = [&](uint16_t x) -> float {
    int b0 = x * NUM_BANDS / W, b1 = max<int>(b0 + 1, (x + 1) * NUM_BANDS / W);
    float v = 0;
    for (int k = b0; k < b1 && k < NUM_BANDS; k++) v = fmaxf(v, s.spec[k]);
    return v;
  };
  const float fall = 0.55f + (z.sx / 255.0f) * 0.4f;

  switch (z.fx) {
    case 50: {  // Equalizador: uma faixa de frequência por coluna
      float smooth = 0.55f + (z.sx / 255.0f) * 0.4f;
      for (int k = 0; k < NUM_BANDS; k++) {
        float v = clamp01(audioData.bands[k] * sens);
        s.spec[k] = v > s.spec[k] ? v : s.spec[k] * smooth;
      }
      fill_solid(b, L, CRGB::Black);
      for (uint16_t x = 0; x < W && x < 64; x++) {
        int b0 = x * NUM_BANDS / W, b1 = max<int>(b0 + 1, (x + 1) * NUM_BANDS / W);
        float v = 0;
        for (int k = b0; k < b1 && k < NUM_BANDS; k++) v = fmaxf(v, s.spec[k]);
        float hgt = v * H;
        s.colPeak[x] = fmaxf(hgt, s.colPeak[x] - 6.0f * dt);
        for (uint16_t y = 0; y < H; y++) {
          if (y < hgt) XY(x, y) = blend3(z.col, H > 1 ? y * 255 / (H - 1) : 0);
        }
        int py = (int)s.colPeak[x];
        if (s.colPeak[x] > 0.3f && py < H) XY(x, py) = CRGB::White;
      }
      break;
    }

    case 51: {  // VU painel: o painel enche com o volume
      float lvl = clamp01(audioData.vol * sens);
      s.env = follow(s.env, lvl, z.sx);
      fill_solid(b, L, CRGB::Black);
      for (uint16_t x = 0; x < W; x++) {
        float w = 1.0f - 0.35f * fabsf(x - cx) / (cx > 0 ? cx : 1);   // meio sobe mais
        float hgt = s.env * w * H;
        for (uint16_t y = 0; y < H && y < hgt; y++) XY(x, y) = blend3(z.col, H > 1 ? y * 255 / (H - 1) : 0);
      }
      break;
    }

    case 52: {  // Ondas na batida 2D: anéis saem do centro
      fadeToBlackBy(b, L, 60);
      if (newBeat(s) && audioData.bass * sens > 0.15f) {
        for (int k = 0; k < 6; k++) if (s.ripple[k] < 0) { s.ripple[k] = 0; break; }
      }
      float maxR = sqrtf(cx * cx + cy * cy) + 1;
      float spd = 3 + z.sx / 20.0f;
      for (int k = 0; k < 6; k++) {
        if (s.ripple[k] < 0) continue;
        s.ripple[k] += spd * dt;
        if (s.ripple[k] > maxR) { s.ripple[k] = -1; continue; }
        CRGB col = (k % 2) ? z.col[1] : z.col[0];
        col.nscale8_video(255 - (uint8_t)(s.ripple[k] / maxR * 200));
        for (uint16_t x = 0; x < W; x++)
          for (uint16_t y = 0; y < H; y++) {
            float d = sqrtf((x - cx) * (x - cx) + (y - cy) * (y - cy));
            if (fabsf(d - s.ripple[k]) < 0.6f) XY(x, y) += col;
          }
      }
      break;
    }

    case 53: {  // Pulso do centro: losango que cresce com o grave
      float lvl = clamp01(audioData.bass * sens);
      if (newBeat(s)) lvl = 1.0f;
      s.env = follow(s.env, lvl, z.sx);
      float maxD = cx + cy + 1, r = s.env * maxD;
      for (uint16_t x = 0; x < W; x++)
        for (uint16_t y = 0; y < H; y++) {
          float d = fabsf(x - cx) + fabsf(y - cy);
          XY(x, y) = d <= r ? blend(z.col[0], z.col[1], (uint8_t)(d / maxD * 255)) : CRGB::Black;
        }
      break;
    }

    case 54: {  // Fogo largo: uma chama por coluna
      uint8_t cooling = 90 - z.ix / 4, sparking = 50 + z.sx / 2;
      for (uint16_t x = 0; x < W; x++) {
        uint8_t* heat = s.heat + x * H;
        for (uint16_t y = 0; y < H; y++) heat[y] = qsub8(heat[y], random8(0, ((cooling * 10) / H) + 2));
        for (int y = H - 1; y >= 2; y--) heat[y] = (heat[y - 1] + heat[y - 2] + heat[y - 2]) / 3;
        if (random8() < sparking) { int y = random8(min<int>(2, H)); heat[y] = qadd8(heat[y], random8(160, 255)); }
        for (uint16_t y = 0; y < H; y++) XY(x, y) = heatCol(heat[y]);
      }
      break;
    }

    case 55: {  // Chuva digital: gotas caem por coluna
      uint8_t every = 1 + (255 - z.sx) / 45;
      if (s.frame % every == 0) {
        for (uint16_t x = 0; x < W; x++) {
          for (uint16_t y = 0; y + 1 < H; y++) XY(x, y) = XY(x, y + 1);
          XY(x, H - 1) = (random8() < 10 + z.ix / 4) ? z.col[0] : scaled(XY(x, H - 1), 90);
        }
      }
      break;
    }

    case 56: {  // Arco-íris diagonal
      uint8_t off = (uint8_t)((now * (uint32_t)(z.sx + 1)) >> 11);
      uint8_t k = 4 + z.ix / 8;
      for (uint16_t x = 0; x < W; x++)
        for (uint16_t y = 0; y < H; y++) XY(x, y) = hueCol((uint8_t)((x + y) * k + off), 255, 255);
      break;
    }

    case 57: {  // Plasma
      uint32_t t = (now * (uint32_t)(z.sx + 8)) >> 7;
      uint8_t k = 8 + z.ix / 6;
      for (uint16_t x = 0; x < W; x++)
        for (uint16_t y = 0; y < H; y++) {
          uint8_t v = sin8(x * k + t) / 3 + sin8(y * k + t / 2) / 3 + sin8((x + y) * k / 2 + t / 3) / 3;
          XY(x, y) = ColorFromPalette(MC ? userPal : CRGBPalette16(RainbowColors_p), v * 3, 255, LINEARBLEND);
        }
      break;
    }

    case 58: {  // Barras do meio: cada coluna cresce do meio pra cima e pra baixo
      updSpec(fall);
      fill_solid(b, L, CRGB::Black);
      float half = H / 2.0f;
      for (uint16_t x = 0; x < W; x++) {
        float h = colLvl(x) * half;
        for (uint16_t y = 0; y < H; y++) {
          float d = fabsf(y - cy);
          if (d < h || (h > 0.15f && d < 0.6f)) XY(x, y) = blend3(z.col, (uint8_t)fminf(255, d / half * 255));
        }
      }
      break;
    }

    case 59: {  // Cascata do som: o espectro entra por cima e vai descendo
      updSpec(0.7f);
      uint8_t every = 1 + (255 - z.sx) / 40;
      if (s.frame % every == 0) {
        for (uint16_t x = 0; x < W; x++) {
          for (uint16_t y = 0; y + 1 < H; y++) XY(x, y) = XY(x, y + 1);
          float v = colLvl(x);
          XY(x, H - 1) = v > 0.08f ? hueCol((uint8_t)(x * 255 / max<uint16_t>(1, W)), 255, (uint8_t)(v * 255)) : CRGB::Black;
        }
      }
      break;
    }

    case 60: {  // Colunas na batida: cada batida acende colunas inteiras
      fadeToBlackBy(b, L, 10 + z.sx / 5);
      if (newBeat(s) && audioData.bass * sens > 0.12f) {
        uint8_t n = 1 + (uint8_t)(clamp01(audioData.bass * sens) * (W / 2));
        CRGB c = z.col[audioData.beatCount & 1];
        for (uint8_t k = 0; k < n; k++) {
          uint16_t x = random16(W);
          for (uint16_t y = 0; y < H; y++) XY(x, y) = c;
        }
      }
      break;
    }

    case 61: {  // Fogo no som: cada coluna pega fogo com a sua faixa de frequência
      updSpec(0.75f);
      uint8_t cooling = 110 - z.sx / 3;
      for (uint16_t x = 0; x < W; x++) {
        uint8_t* heat = s.heat + x * H;
        float v = colLvl(x);
        for (uint16_t y = 0; y < H; y++) heat[y] = qsub8(heat[y], random8(0, ((cooling * 10) / H) + 2));
        for (int y = H - 1; y >= 2; y--) heat[y] = (heat[y - 1] + heat[y - 2] + heat[y - 2]) / 3;
        if (H >= 2) heat[1] = (heat[1] + heat[0]) / 2;
        if (v > 0.1f && random8() < (uint8_t)(v * 255)) {
          int y = random8(min<int>(2, H));
          heat[y] = qadd8(heat[y], 120 + (uint8_t)(v * 135));
        }
        for (uint16_t y = 0; y < H; y++) XY(x, y) = heatCol(heat[y]);
      }
      break;
    }

    case 62: {  // Equalizador arco-íris
      updSpec(fall);
      fill_solid(b, L, CRGB::Black);
      for (uint16_t x = 0; x < W && x < 64; x++) {
        float hgt = colLvl(x) * H;
        s.colPeak[x] = fmaxf(hgt, s.colPeak[x] - 6.0f * dt);
        uint8_t hue = (uint8_t)(x * 255 / max<uint16_t>(1, W));
        for (uint16_t y = 0; y < H && y < hgt; y++) XY(x, y) = hueCol(hue + y * 6);
        int py = (int)s.colPeak[x];
        if (s.colPeak[x] > 0.3f && py < H) XY(x, py) = CRGB::White;
      }
      break;
    }

    case 63: {  // Pontos dançando: um ponto por coluna na altura do som, com rastro
      updSpec(0.8f);
      fadeToBlackBy(b, L, 120 - z.sx / 3);
      for (uint16_t x = 0; x < W; x++) {
        float v = colLvl(x);
        if (v < 0.05f) continue;
        uint16_t y = (uint16_t)(v * (H - 1) + 0.5f);
        XY(x, y) = blend(z.col[0], z.col[1], (uint8_t)(x * 255 / max<uint16_t>(1, W - 1)));
      }
      break;
    }

    case 64: {  // Flash na batida: o painel todo pisca na batida e brilha com os agudos
      if (newBeat(s) && audioData.bass * sens > 0.12f) s.env = 1.0f;
      else s.env *= 0.80f + (z.sx / 255.0f) * 0.17f;
      fill_solid(b, L, scaled(z.col[0], (uint8_t)(s.env * 255)));
      uint8_t sparks = (uint8_t)(clamp01(audioData.treble * sens) * L / 4);
      for (uint8_t k = 0; k < sparks; k++) b[random16(L)] = z.col[1];
      break;
    }

    case 65: {  // Onda do som: o volume vai correndo da direita pra esquerda
      float lvl = clamp01(audioData.vol * sens);
      uint8_t every = 1 + (255 - z.sx) / 40;
      if (s.frame % every == 0) {
        uint16_t n = min<uint16_t>(W, 64);
        for (uint16_t x = 0; x + 1 < n; x++) s.colPeak[x] = s.colPeak[x + 1];
        if (n) s.colPeak[n - 1] = lvl;
      }
      fill_solid(b, L, CRGB::Black);
      float half = H / 2.0f;
      for (uint16_t x = 0; x < W && x < 64; x++) {
        float a = s.colPeak[x] * half;
        for (uint16_t y = 0; y < H; y++) {
          float d = fabsf(y - cy);
          if (d < a || (a > 0.1f && d < 0.6f)) XY(x, y) = blend(z.col[0], z.col[1], (uint8_t)fminf(255, d / half * 255));
        }
      }
      break;
    }

    case 66: {  // Quadrados do centro: quadrados crescem do meio com o volume
      float lvl = clamp01(audioData.vol * sens);
      if (newBeat(s)) lvl = fmaxf(lvl, 0.9f);
      s.env = follow(s.env, lvl, z.sx);
      float maxD = fmaxf(cx, cy) + 0.5f, r = s.env * (maxD + 0.5f);
      for (uint16_t x = 0; x < W; x++)
        for (uint16_t y = 0; y < H; y++) {
          float d = fmaxf(fabsf(x - cx), fabsf(y - cy));
          XY(x, y) = d < r ? blend3(z.col, (uint8_t)fminf(255, d / maxD * 255)) : CRGB::Black;
        }
      break;
    }

    case 67: {  // Chuva no som: gotas caem mais onde a frequência daquela coluna está forte
      updSpec(0.75f);
      uint8_t every = 1 + (255 - z.sx) / 45;
      if (s.frame % every == 0) {
        for (uint16_t x = 0; x < W; x++) {
          for (uint16_t y = 0; y + 1 < H; y++) XY(x, y) = XY(x, y + 1);
          float v = colLvl(x);
          XY(x, H - 1) = (v > 0.1f && random8() < (uint8_t)(v * 230))
                             ? hueCol((uint8_t)(x * 255 / max<uint16_t>(1, W)))
                             : scaled(XY(x, H - 1), 70);
        }
      }
      break;
    }

    default:
      fill_solid(b, L, CRGB::Black);
  }
}

void renderZone(uint8_t zi, CRGB* dest, uint16_t count) {
  Zone& z = zones[zi];
  if (count == 0) return;

  // efeitos de painel: desenha em grade (colunas x linhas) e converte pra ordem da fita
  if (is2D(z.fx)) {
    // zona normal (sem painel) = uma barra só: 1 coluna com todos os LEDs
    uint16_t W = z.mw ? z.mw : 1, H = count / W;
    if (H == 0) { W = count; H = 1; }
    uint16_t L = W * H;
    if (!ensureBuf(zi, L)) return;
    draw2D(zi, W, H);
    CRGB* src = zs[zi].buf;
    for (uint16_t i = 0; i < count; i++) {
      CRGB c = CRGB::Black;
      if (i < L) {
        uint16_t x = i / H, y = i % H;
        if (z.ms && (x & 1)) y = H - 1 - y;   // zigue-zague: colunas ímpares descem
        c = src[x * H + y];
      }
      if (z.bri < 255) c.nscale8_video(z.bri);
      dest[z.rev ? (count - 1 - i) : i] = c;
    }
    return;
  }

  // efeito de fita (1D) numa zona de painel: cada coluna mostra o efeito de baixo pra cima
  if (z.mw > 0 && z.mw < count) {
    uint16_t W = z.mw, H = count / W;
    uint16_t hh = H / 2;
    uint16_t L = z.mir ? (H - hh) : H;
    if (!ensureBuf(zi, L)) return;
    draw(zi, L);
    CRGB* src = zs[zi].buf;
    for (uint16_t i = 0; i < count; i++) {
      CRGB c = CRGB::Black;
      if (i < W * H) {
        uint16_t x = i / H, y = i % H;
        if (z.ms && (x & 1)) y = H - 1 - y;
        uint16_t si = z.mir ? ((y >= hh) ? (y - hh) : (hh - 1 - y)) : y;
        if (si >= L) si = L - 1;
        c = src[si];
      }
      if (z.bri < 255) c.nscale8_video(z.bri);
      dest[z.rev ? (count - 1 - i) : i] = c;
    }
    return;
  }

  uint16_t half = count / 2;
  uint16_t L = z.mir ? (count - half) : count;
  if (!ensureBuf(zi, L)) return;
  draw(zi, L);

  CRGB* src = zs[zi].buf;
  for (uint16_t i = 0; i < count; i++) {
    uint16_t si;
    if (z.mir) si = (i >= half) ? (i - half) : (half - 1 - i);
    else si = i;
    if (si >= L) si = L - 1;
    CRGB c = src[si];
    if (z.bri < 255) c.nscale8_video(z.bri);
    dest[z.rev ? (count - 1 - i) : i] = c;
  }
}
