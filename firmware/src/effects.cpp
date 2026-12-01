// Efeitos. Cada zona desenha num buffer próprio (s.buf, tamanho L) e depois
// é copiada pra fita aplicando espelhar / inverter / brilho da zona.
#include "shared.h"

const EffectInfo EFFECTS[] = {
  // --- normais ---
  {"Cor sólida",            false, 1, "—",          "—"},
  {"Respirar",              false, 1, "Velocidade", "Brilho mínimo"},
  {"Arco-íris",             false, 0, "Velocidade", "Tamanho das cores"},
  {"Degradê das cores",     false, 3, "Velocidade", "—"},
  {"Cometa",                false, 1, "Velocidade", "Tamanho do rastro"},
  {"Vai e volta",           false, 1, "Velocidade", "Tamanho do rastro"},
  {"Cintilar",              false, 2, "Velocidade", "Quantidade"},
  {"Fogo",                  false, 0, "Faíscas",    "Altura da chama"},
  {"Polícia",               false, 0, "Velocidade", "—"},
  {"Estrobo",               false, 2, "Velocidade", "—"},
  {"Corrida",               false, 2, "Velocidade", "—"},
  {"Ondas de cor",          false, 2, "Velocidade", "Tamanho das ondas"},
  {"Confete",               false, 0, "Velocidade", "Quantidade"},
  // --- música (microfone) ---
  {"VU do centro",          true,  3, "Queda",      "Sensibilidade"},
  {"VU barra",              true,  3, "Queda",      "Sensibilidade"},
  {"Pulso no grave",        true,  2, "Queda",      "Sensibilidade"},
  {"Espectro",              true,  3, "Suavidade",  "Sensibilidade"},
  {"Ondas na batida",       true,  2, "Velocidade", "Sensibilidade"},
  {"Estrobo na batida",     true,  2, "Duração",    "Sensibilidade"},
  {"Faíscas no som",        true,  3, "Queda",      "Sensibilidade"},
  {"Cor da música",         true,  0, "Queda",      "Sensibilidade"},
  {"Cachoeira",             true,  0, "Velocidade", "Sensibilidade"},
  {"Fogo musical",          true,  0, "Altura",     "Sensibilidade"},
  {"Graves e agudos",       true,  2, "Queda",      "Sensibilidade"},
  {"Cometa na batida",      true,  2, "Velocidade", "Rastro"},
};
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
  float ripple[6];
  uint8_t rippleHue[6];
  float comet[4];
  uint32_t frame;
  uint32_t t0;
};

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
  s.frame = 0;
  s.t0 = 0;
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

static bool newBeat(ZoneState& s) {
  if (audioData.beatCount != s.beatSeen) {
    s.beatSeen = audioData.beatCount;
    return true;
  }
  return false;
}

static void fire(ZoneState& s, uint16_t L, uint8_t cooling, uint8_t sparking) {
  uint8_t* heat = s.heat;
  for (uint16_t i = 0; i < L; i++) heat[i] = qsub8(heat[i], random8(0, ((cooling * 10) / L) + 2));
  for (int k = L - 1; k >= 2; k--) heat[k] = (heat[k - 1] + heat[k - 2] + heat[k - 2]) / 3;
  if (random8() < sparking) {
    int y = random8(min<int>(7, L));
    heat[y] = qadd8(heat[y], random8(160, 255));
  }
  for (uint16_t j = 0; j < L; j++) s.buf[j] = HeatColor(heat[j]);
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
      fill_rainbow(b, L, hue, 1 + z.ix / 16);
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
      if (phase == 0 || phase == 2) fill_solid(b, half, CRGB::Red);
      if (phase == 4 || phase == 6) fill_solid(b + half, L - half, CRGB::Blue);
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
        if (random8() < 40 + z.ix / 2) b[random16(L)] += CHSV(random8(), 200, 255);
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
      fill_solid(b, L, CHSV(audioData.domBand * 15, 255, (uint8_t)(s.env * 255)));
      break;
    }

    case 21: {  // Cachoeira
      uint8_t every = 1 + (255 - z.sx) / 40;
      if (s.frame % every == 0) {
        for (int i = L - 1; i > 0; i--) b[i] = b[i - 1];
        float lvl = clamp01(audioData.vol * sens);
        b[0] = CHSV(audioData.domBand * 15, 255, (uint8_t)(lvl * 255));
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

    default:
      fill_solid(b, L, CRGB::Black);
  }
}

void renderZone(uint8_t zi, CRGB* dest, uint16_t count) {
  Zone& z = zones[zi];
  if (count == 0) return;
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
