#pragma once
#include <Arduino.h>
#include <FastLED.h>

#ifndef FW_VERSION
#define FW_VERSION "dev"
#endif

#define MAX_LEDS 600
#define MAX_ZONES 12
#define NUM_BANDS 16

struct Zone {
  char name[24];
  uint16_t start;
  uint16_t count;
  uint8_t fx;
  uint8_t sx;   // velocidade / suavidade
  uint8_t ix;   // intensidade / sensibilidade
  uint8_t bri;  // brilho da zona
  CRGB col[3];
  bool on;
  bool rev;
  bool mir;
  uint8_t mw;   // painel: número de colunas (tiras). 0 = fita normal
  bool ms;      // painel ligado em zigue-zague
  bool mc;      // "minhas cores": efeitos de cor fixa (arco-íris, fogo...) usam as 3 cores da zona
};

struct HwConfig {
  uint16_t ledCount;
  uint8_t dataPin;      // 16 ou 2
  uint8_t order;        // 0 GRB, 1 RGB, 2 BRG, 3 RBG, 4 GBR, 5 BGR
  int8_t relayPin;      // -1 = sem relé
  bool relayActiveHigh;
  uint8_t mAPerLed;     // consumo de 1 LED em branco total (mA)
  uint16_t maxmA;       // limite total (0 = sem limite)
};

struct AudioConfig {
  uint8_t type;         // 0 desligado, 1 PDM, 2 I2S padrão
  int8_t pinData;
  int8_t pinClk;        // PDM: clock / I2S: SCK
  int8_t pinWs;         // só I2S padrão
  uint8_t channel;      // 0 esquerdo, 1 direito
  uint8_t gain;         // 40 = x1
  uint8_t squelch;      // corte de ruído
  bool agc;             // ajuste automático
};

struct WifiConfig {
  char apName[33];
  char apPass[65];
  char staSsid[33];
  char staPass[65];
};

struct AudioData {
  float vol;                // 0..1
  float bands[NUM_BANDS];   // 0..1
  float bass;
  float mid;
  float treble;
  uint32_t beatCount;       // batidas do grave
  uint32_t lastBeatMs;
  uint32_t hiBeatCount;     // batidas dos agudos (chimbal, prato)
  uint32_t lastHiBeatMs;
  uint8_t domBand;
  float raw;                // nível bruto (antes do corte), pra medidor
};

struct EffectInfo {
  const char* name;
  bool audio;
  uint8_t colors;           // quantas cores o efeito usa
  const char* speedLabel;
  const char* intensityLabel;
  const char* cat;          // categoria mostrada no app
};

extern HwConfig hw;
extern AudioConfig audioCfg;
extern WifiConfig wifiCfg;
extern Zone zones[MAX_ZONES];
extern uint8_t zoneCount;
extern bool powerOn;
extern uint8_t masterBri;
extern AudioData audioData;
extern bool audioRunning;

extern const EffectInfo EFFECTS[];
extern const uint8_t EFFECT_COUNT;

void audioBegin();
void audioPause(bool pause);   // para o microfone durante a atualização (OTA)
void renderZone(uint8_t zi, CRGB* dest, uint16_t count);
void resetZoneState(uint8_t zi);
